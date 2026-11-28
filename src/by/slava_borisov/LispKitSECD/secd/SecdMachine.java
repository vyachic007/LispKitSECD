package by.slava_borisov.LispKitSECD.secd;

import by.slava_borisov.LispKitSECD.ast.Ast;
import by.slava_borisov.LispKitSECD.model.LispValue;

import java.math.BigInteger;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.StringJoiner;
import java.util.function.BiFunction;

public class SecdMachine {

    private final Ast ast = new Ast();

    // Четыре регистра SECD-машины
    private Deque<LispValue> s;    // Стек вычислений
    private SecdEnvironment e;     // Окружение переменных
    private List<Integer> c;       // Список команд
    private Deque<DumpFrame> d;     // Хранилище предыдущих состояний

    private interface DumpFrame {
    }

    // Сохранение оставшихся команд при условном переходе
    private record JoinFrame(List<Integer> control
    ) implements DumpFrame {
    }

    // Сохранение регистров при вызове функции
    private record ReturnFrame(
            Deque<LispValue> stack,
            SecdEnvironment environment,
            List<Integer> control
    ) implements DumpFrame {
    }

    ///ВЫПОЛЕНИЕ
    public LispValue execute(String input) {
        int root = ast.parse(input);

        s = new ArrayDeque<>();
        e = SecdEnvironment.empty();
        c = ast.getElements(root);
        d = new ArrayDeque<>();

        int step = 0;

        printState(step, "Начальное состояние");

        // Последовательное выполнение команд регистра C
        while (!c.isEmpty()) {
            String command = ast.getAtom(c.get(0)).toUpperCase(Locale.ROOT);

            if (command.equals("STOP")) {
                if (s.isEmpty()) {
                    throw new IllegalStateException("STOP: стек не содержит результата");
                }

                // Вывод конечного состояния машины и возврат результата с вершины стека
                printState(++step, command);

                return s.peek();
            }

            c = c.subList(1, c.size()); //удаляем 1 команду

            switch (command) {
                //в стек команду
                case "LDC" -> s.push(readValue(nextOperand()));

                // Загрузка значения переменной из окружения E в стек S
                case "LD" -> loadVariable();

                // Арифметические операции
                case "ADD" -> arithmetic(BigInteger::add);
                case "SUB" -> arithmetic(BigInteger::subtract);
                case "MUL" -> arithmetic(BigInteger::multiply);

                case "DIVE" -> arithmetic(
                        (a, b) -> a.divide(nonZero(b)));

                case "REM" -> arithmetic(
                        (a, b) -> a.remainder(nonZero(b)));

                // Операции сравнения
                case "EQ" -> {
                    LispValue right = pop();
                    LispValue left = pop();

                    s.push(booleanValue(equal(left, right)));
                }

                case "LEQ" -> {
                    BigInteger right = requireNumber(pop());
                    BigInteger left = requireNumber(pop());

                    s.push(booleanValue(left.compareTo(right) <= 0));
                }

                // Создание CONS-ячейки из двух значений стека
                case "CONS" -> {
                    LispValue head = pop();
                    LispValue tail = pop();

                    s.push(LispValue.cons(head, tail));
                }

                case "CAR" -> s.push(requireCons(pop()).getHead());

                case "CDR" -> s.push(requireCons(pop()).getTail());

                case "ATOM" -> s.push(booleanValue(pop().isAtom()));

                // Условное ветвление
                case "SEL" -> select();
                case "JOIN" -> join();

                // Создание замыкания функции и помещение его в стек S
                case "LDF" -> loadFunction();

                // Вызов функции с сохранением текущего состояния машины
                case "AP" -> apply(false);

                // Возврат из функции и восстановление предыдущего состояния машины
                case "RTN" -> returnFromFunction();

                // Создание временного окружения и рекурсивный вызов
                case "DUM" -> e = e.dummy();

                case "RAP" -> apply(true);

                default -> throw new IllegalArgumentException("Неизвестная команда SECD: " + command);
            }

            printState(++step, command);
        }

        throw new IllegalStateException(
                "Программа завершилась без команды STOP");
    }

    // Извлечение следующего операнда из регистра C
    private int nextOperand() {
        if (c.isEmpty()) {
            throw new IllegalArgumentException("Отсутствует операнд команды");
        }

        int operand = c.get(0);

        c = c.subList(1, c.size());

        return operand;
    }

    // Извлечение значения с вершины стека S
    private LispValue pop() {
        if (s.isEmpty()) {
            throw new IllegalStateException("Недостаточно значений в стеке S");
        }

        return s.pop();
    }

    /// Преобразование узлов AST в значения SECD-машины
    private LispValue readValue(int address) {
        if (address == Ast.NIL) {
            return LispValue.nil();
        }

        // Если ячейка является атомом, определяем тип значения
        if (ast.isAtom(address)) {
            String value = ast.getAtom(address);

            // Обработка пустого списка, записанного как NIL
            if (value.equalsIgnoreCase("NIL")) {
                return LispValue.nil();
            }

            //строка в число
            if (value.matches("-?\\d+")) {
                return LispValue.number(new BigInteger(value));
            }

            // Преобразование логических значений к виду T или F
            if (value.equalsIgnoreCase("T")
                    || value.equalsIgnoreCase("F")) {
                return LispValue.symbol(
                        value.toUpperCase(Locale.ROOT));
            }

            // Остальные атомы представляются как символы
            return LispValue.symbol(value);
        }

        List<Integer> elements = ast.getElements(address);

        LispValue result = LispValue.nil();

        // Рекурсивное преобразование элементов и построение списка справа налево
        for (int i = elements.size() - 1; i >= 0; i--) {
            result = LispValue.cons(
                    readValue(elements.get(i)),
                    result);
        }

        return result;
    }


    /// LD: загрузка значения переменной из окружения E в стек S
    private void loadVariable() {
        List<Integer> indexes = ast.getElements(nextOperand());

        if (indexes.size() != 2) {
            throw new IllegalArgumentException("LD: ожидается индексная пара (b m)");
        }

        int b = readIndex(indexes.get(0)); // Номер подсписка окружения
        int m = readIndex(indexes.get(1)); // Позиция значения в подсписке

        // Получение значения из окружения E и помещение его в стек S
        s.push(e.lookup(b, m));
    }

    private int readIndex(int address) {
        try {
            return Integer.parseInt(ast.getAtom(address));
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("LD: индексы должны быть целыми числами");
        }
    }

    // Выполнение арифметической операции над двумя значениями стека
    private void arithmetic(BiFunction<BigInteger, BigInteger, BigInteger> operation) {
        //правый и левый из СТЕКА
        BigInteger right = requireNumber(pop());
        BigInteger left = requireNumber(pop());

        //вып операцию и снова в стек
        s.push(LispValue.number(operation.apply(left, right)));
    }

    private BigInteger requireNumber(LispValue value) {
        if (!value.isNumber()) {
            throw new IllegalArgumentException("Ожидалось число, получено: " + value);
        }

        return value.getNumber();
    }

    private BigInteger nonZero(BigInteger value) {
        if (value.signum() == 0) {
            throw new ArithmeticException("Деление на ноль");
        }

        return value;
    }

    private LispValue requireCons(LispValue value) {
        if (!value.isCons()) {
            throw new IllegalArgumentException("Ожидалась CONS-ячейка, получено: " + value);
        }

        return value;
    }

    private LispValue booleanValue(boolean value) {
        return LispValue.symbol(value ? "T" : "F");
    }


    /// EQ: сравнение двух значений на равенство
    private boolean equal(LispValue first, LispValue second) {

        // Значения разных типов не могут быть равны
        if (first.getType() != second.getType()) {
            return false;
        }

        return switch (first.getType()) {
            case NUMBER -> first.getNumber().equals(second.getNumber());
            case SYMBOL -> first.getSymbol().equals(second.getSymbol());

            //пустые всегда равны
            case NIL -> true;

            // Рекурсивное сравнение головы и хвоста списков
            case CONS -> equal(
                    first.getHead(), second.getHead())
                    && equal(
                    first.getTail(), second.getTail());

            // Проверка, являются ли замыкания одним объектом
            case FUNCTION -> first == second;
        };
    }


    /// SEL: выбор ветви в зависимости от логического значения
    private void select() {
        // Получение списков команд для истинной и ложной ветвей
        List<Integer> trueBranch = ast.getElements(nextOperand());
        List<Integer> falseBranch = ast.getElements(nextOperand());

        // Извлечение результата условия из стека S
        LispValue condition = pop();

        // Проверка, что условие является логическим значением T или F
        if (condition.getType() != LispValue.Type.SYMBOL
                || (!condition.getSymbol().equals("T")
                && !condition.getSymbol().equals("F"))) {
            throw new IllegalArgumentException("SEL: условие должно быть T или F");
        }

        // Сохранение оставшихся команд в регистре D
        d.push(new JoinFrame(c));

        // Загрузка выбранной ветви в регистр C
        c = condition.getSymbol().equals("T")
                ? trueBranch
                : falseBranch;
    }


    /// JOIN: восстановление списка команд после условного перехода
    private void join() {
        // Проверка наличия сохранённого состояния SEL в регистре D
        if (!(d.peek() instanceof JoinFrame frame)) {
            throw new IllegalStateException("JOIN: отсутствует сохранённое состояние SEL");
        }

        // Удаление сохранённого состояния из регистра D
        d.pop();

        // Восстановление списка команд регистра C
        c = frame.control();
    }


    /// LDF: создание замыкания из тела функции и текущего окружения
    private void loadFunction() {
        // Получение адреса списка команд функции
        int body = nextOperand();

        //ф-ция не атом
        if (ast.isAtom(body)) {
            throw new IllegalArgumentException("LDF: ожидается список команд");
        }

        // Создание замыкания и помещение его в стек S
        s.push(LispValue.function(body, e));
    }


    /// AP и RAP: вызов функции и вызов с рекурсивным окружением
    private void apply(boolean recursive) {
        // Извлечение замыкания функции из стека S
        LispValue closure = pop();

        if (!closure.isFunction()) {
            throw new IllegalArgumentException("Ожидалось замыкание функции");
        }

        List<LispValue> arguments = pop().toList();

        List<Integer> body = ast.getElements(closure.getBody());

        SecdEnvironment closureEnvironment = closure.getEnvironment();

        if (recursive) {
            // Проверка соответствия окружения замыкания текущему окружению
            if (closureEnvironment != e) {
                throw new IllegalStateException("RAP: несовпадение рекурсивных окружений");
            }

            // Заполнение временного окружения для рекурсии
            closureEnvironment.fill(arguments);

            // Сохранение регистров S, E и C в регистре D без временного окружения
            d.push(new ReturnFrame(s, e.getParent(), c));

            e = closureEnvironment;
        } else {
            // Сохранение текущего состояния машины в регистре D
            d.push(new ReturnFrame(s, e, c));

            // Расширение окружения функции переданными аргументами
            e = closureEnvironment.extend(arguments);
        }

        s = new ArrayDeque<>();
        c = body;
    }


    /// RTN: возврат из функции и восстановление регистров
    private void returnFromFunction() {
        // Проверка наличия сохранённого состояния вызова функции
        if (!(d.peek() instanceof ReturnFrame frame)) {
            throw new IllegalStateException("RTN: отсутствует состояние вызова функции");
        }

        LispValue result = pop();

        d.pop();

        s = frame.stack();
        e = frame.environment();
        c = frame.control();

        s.push(result);
    }


    // Форматирование значений для вывода содержимого регистров
    private String formatValues(Iterable<LispValue> values) {
        StringJoiner result = new StringJoiner(" ", "(", ")");

        for (LispValue value : values) {
            result.add(value.toString());
        }

        return result.toString();
    }

    // Формирование строкового представления окружения E
    private String formatEnvironment(
            SecdEnvironment environment) {

        StringJoiner result = new StringJoiner(" ", "(", ")");

        SecdEnvironment current = environment;

        while (!current.isEmpty()) {
            // Вывод OMEGA для незаполненного окружения или списка его значений
            result.add(current.isDummy()
                    ? "OMEGA"
                    : formatValues(current.getValues()));

            // Переход к родительскому окружению
            current = current.getParent();
        }

        return result.toString();
    }

    // Формирование строкового представления списка команд регистра C
    private String formatControl(List<Integer> control) {
        StringJoiner result =
                new StringJoiner(" ", "(", ")");

        // Восстановление текстового представления команд по их адресам в AST
        for (int address : control) {
            result.add(ast.restore(address));
        }

        return result.toString();
    }

    // Формирование строкового представления регистра D
    private String formatDump() {
        StringJoiner result = new StringJoiner(" ", "(", ")");

        // Обход сохранённых состояний машины
        for (DumpFrame frame : d) {
            // При условном переходе SEL сохраняется только регистр C
            if (frame instanceof JoinFrame join) {
                result.add("(C="
                        + formatControl(join.control())
                        + ")");

                // При вызове функции AP или RAP сохраняются регистры S, E и C
            } else if (frame instanceof ReturnFrame call) {
                result.add("(S="
                        + formatValues(call.stack())
                        + " E="
                        + formatEnvironment(call.environment())
                        + " C="
                        + formatControl(call.control())
                        + ")");
            }
        }

        return result.toString();
    }

    // Пошаговый вывод состояния всех четырёх регистров
    private void printState(int step, String command) {
        System.out.println("\nШаг " + step + ": " + command);
        System.out.println("S = " + formatValues(s));
        System.out.println("E = " + formatEnvironment(e));
        System.out.println("C = " + formatControl(c));
        System.out.println("D = " + formatDump());
    }
}