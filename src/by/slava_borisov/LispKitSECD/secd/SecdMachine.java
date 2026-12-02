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

    private Deque<LispValue> s;    //стек значений
    private SecdEnvironment e;    //окружение
    private List<Integer> c;       //список команд
    private Deque<DumpFrame> d;    //стек сохранённых состояний

    //общий тип для хранения JoinFrame и ReturnFrame в стеке D
    private interface DumpFrame {
    }

    //record — сокращённая запись класса с конструктором и геттерами
    //хранит команды C для возврата после SEL
    private record JoinFrame(List<Integer> control) implements DumpFrame {
    }

    // S, E и C для возврата из функции
    private record ReturnFrame(
            Deque<LispValue> stack,
            SecdEnvironment environment,
            List<Integer> control
    ) implements DumpFrame {
    }

    ///ВЫПОЛНЕНИЕ
    public LispValue execute(String input) {
        int root = ast.parse(input);

        s = new ArrayDeque<>();
        e = SecdEnvironment.empty();
        c = ast.getElements(root);
        d = new ArrayDeque<>();

        int step = 0;

        printState(step, "Начальное состояние");

        //C по очереди
        while (!c.isEmpty()) {
            String command = ast.getAtom(c.get(0)).toUpperCase(Locale.ROOT);

            if (command.equals("STOP")) {
                if (s.isEmpty()) {
                    throw new IllegalStateException("STOP: стек не содержит результата");
                }

                printState(++step, command);

                return s.peek();
            }

            //убираем текущую команду из C
            c = c.subList(1, c.size());

            switch (command) {

                //загрузка константы в стек S
                case "LDC" -> s.push(readValue(nextOperand()));

                //загрузка переменной из E в S
                case "LD" -> loadVariable();

                case "ADD" -> arithmetic(BigInteger::add);
                case "SUB" -> arithmetic(BigInteger::subtract);
                case "MUL" -> arithmetic(BigInteger::multiply);
                case "DIVE" -> arithmetic(BigInteger::divide);
                case "REM" -> arithmetic(BigInteger::remainder);

                //сравнение
                case "EQ" -> {
                    LispValue right = pop();
                    LispValue left = pop();

                    s.push(booleanValue(equal(left, right)));
                }

                //<=
                case "LEQ" -> {
                    BigInteger right = requireNumber(pop());
                    BigInteger left = requireNumber(pop());

                    s.push(booleanValue(left.compareTo(right) <= 0));
                }

                //создание пары из двух значений стека
                case "CONS" -> {
                    LispValue head = pop();
                    LispValue tail = pop();

                    s.push(LispValue.cons(head, tail));
                }

                case "CAR" -> s.push(requireCons(pop()).getHead());
                case "CDR" -> s.push(requireCons(pop()).getTail());

                case "ATOM" -> s.push(booleanValue(pop().isAtom()));

                //выбор ветви и возврат из неё
                case "SEL" -> select();
                case "JOIN" -> join();

                //замыкания
                case "LDF" -> loadFunction();

                //вызов ф-ции
                case "AP" -> apply(false);

                //возврат из ф-ции
                case "RTN" -> returnFromFunction();

                //создание временного ок-я
                case "DUM" -> e = e.dummy();

                //вызов с рекурсивным окружением
                case "RAP" -> apply(true);

                default -> throw new IllegalArgumentException("Неизвестная команда SECD: " + command);
            }

            printState(++step, command);
        }

        throw new IllegalStateException("Программа завершилась без команды STOP");
    }

    ///Извлечение следующего операнда из C
    private int nextOperand() {
        if (c.isEmpty()) {
            throw new IllegalArgumentException("Отсутствует операнд команды");
        }

        int operand = c.get(0);

        c = c.subList(1, c.size());

        return operand;
    }

    ///Извлечение значения из стека S
    private LispValue pop() {
        if (s.isEmpty()) {
            throw new IllegalStateException("Недостаточно значений в стеке S");
        }

        return s.pop();
    }

    ///Преобразование узлов AST в значения SECD-машины
    private LispValue readValue(int address) {
        if (address == Ast.NIL) {
            return LispValue.nil();
        }

        //если это атом, определяем его тип
        if (ast.isAtom(address)) {
            String value = ast.getAtom(address);

            if (value.equalsIgnoreCase("NIL")) {
                return LispValue.nil();
            }

            //преобразуем строку в число
            if (value.matches("-?\\d+")) {
                return LispValue.number(new BigInteger(value));
            }

            //приводим логические значения к T или F
            if (value.equalsIgnoreCase("T") || value.equalsIgnoreCase("F")) {
                return LispValue.symbol(value.toUpperCase(Locale.ROOT));
            }

            return LispValue.symbol(value);
        }

        List<Integer> elements = ast.getElements(address);

        LispValue result = LispValue.nil();

        //собираем список справа налево через CONS
        for (int i = elements.size() - 1; i >= 0; i--) {
            result = LispValue.cons(readValue(elements.get(i)), result);
        }

        return result;
    }

    ///LD: загрузка переменной из окружения E в стек S
    private void loadVariable() {
        List<Integer> indexes = ast.getElements(nextOperand());

        if (indexes.size() != 2) {
            throw new IllegalArgumentException("LD: ожидается индексная пара (b m)");
        }

        int b = readIndex(indexes.get(0)); //номер подсписка
        int m = readIndex(indexes.get(1)); //номер элемента

        s.push(e.lookup(b, m));
    }


    ///Преобразование индекса окружения в число
    private int readIndex(int address) {
        try {
            return Integer.parseInt(ast.getAtom(address));
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("LD: индексы должны быть целыми числами");
        }
    }


    ///Выполнение арифметической операции
    private void arithmetic(BiFunction<BigInteger, BigInteger, BigInteger> operation) {

        //достаём два числа из стека
        BigInteger right = requireNumber(pop());
        BigInteger left = requireNumber(pop());

        //выполняем переданную операцию и кладём результат в стек
        s.push(LispValue.number(operation.apply(left, right)));
    }

    ///Получение числового значения
    private BigInteger requireNumber(LispValue value) {
        if (!value.isNumber()) {
            throw new IllegalArgumentException("Ожидалось число, получено: " + value);
        }

        return value.getNumber();
    }

    ///Проверка, является ли значение CONS-ячейкой
    private LispValue requireCons(LispValue value) {
        if (!value.isCons()) {
            throw new IllegalArgumentException("Ожидалась CONS-ячейка, получено: " + value);
        }

        return value;
    }

    ///Преобразование логического значения в T или F
    private LispValue booleanValue(boolean value) {
        return LispValue.symbol(value ? "T" : "F");
    }

    ///EQ: сравнение двух значений
    private boolean equal(LispValue first, LispValue second) {
        //значения разных типов не равны
        if (first.getType() != second.getType()) {
            return false;
        }

        return switch (first.getType()) {
            case NUMBER -> first.getNumber().equals(second.getNumber());
            case SYMBOL -> first.getSymbol().equals(second.getSymbol());

            //пустые списки равны
            case NIL -> true;

            //сравниваем голову и хвост списков
            case CONS -> equal(first.getHead(), second.getHead())
                    && equal(first.getTail(), second.getTail());

            //проверяем, одна ли это функция
            case FUNCTION -> first == second;
        };
    }

    ///SEL: выбор ветви по значению условия
    private void select() {
        //получаем команды обеих ветвей
        List<Integer> trueBranch = ast.getElements(nextOperand());
        List<Integer> falseBranch = ast.getElements(nextOperand());

        LispValue condition = pop();

        //условие T или F
        if (condition.getType() != LispValue.Type.SYMBOL
                || (!condition.getSymbol().equals("T")
                && !condition.getSymbol().equals("F"))) {
            throw new IllegalArgumentException("SEL: условие должно быть T или F");
        }

        //сохраняем оставшиеся команды в D, чтобы потом к ним вернуться
        d.push(new JoinFrame(c));

        //выбираем нужную ветвь
        c = condition.getSymbol().equals("T") ? trueBranch : falseBranch;
    }

    ///JOIN: возврат после условного перехода
    private void join() {

        //instanceof проверяет, сохранены ли команды после SEL
        //если да, получаем объект frame
        if (!(d.peek() instanceof JoinFrame frame)) {
            throw new IllegalStateException("JOIN: отсутствует сохранённое состояние SEL");
        }

        d.pop();

        //возвращаем сохранённые команды в C
        c = frame.control();
    }

    ///LDF: создание замыкания функции
    private void loadFunction() {
        int body = nextOperand();

        //тело функции должно быть списком команд
        if (ast.isAtom(body)) {
            throw new IllegalArgumentException("LDF: ожидается список команд");
        }

        //замыкание хранит тело функции и её окружение
        s.push(LispValue.function(body, e));
    }

    ///AP и RAP: вызов функции
    private void apply(boolean recursive) {
        //ф-ию из стека
        LispValue closure = pop();

        if (!closure.isFunction()) {
            throw new IllegalArgumentException("Ожидалось замыкание функции");
        }

        //получаем аргументы, команды и окружение функции
        List<LispValue> arguments = pop().toList();

        List<Integer> body = ast.getElements(closure.getBody());

        SecdEnvironment closureEnvironment = closure.getEnvironment();

        if (recursive) {

            //RAP: проверяем, что функция использует текущее окружение
            if (closureEnvironment != e) {
                throw new IllegalStateException("RAP: несовпадение рекурсивных окружений");
            }

            //заполняем временное окружение
            closureEnvironment.fill(arguments);

            //сохраняем регистры для возврата без временного окружения
            d.push(new ReturnFrame(s, e.getParent(), c));

        } else {

            //AP: сохраняем текущие регистры для возврата
            d.push(new ReturnFrame(s, e, c));

            //добавляем аргументы в окружение функции
            e = closureEnvironment.extend(arguments);
        }

        //запускаем функцию с пустым стеком и её командами
        s = new ArrayDeque<>();
        c = body;
    }


    ///RTN: возврат из функции
    private void returnFromFunction() {
        //проверяем, что в D сохранено состояние вызова функции
        if (!(d.peek() instanceof ReturnFrame frame)) {
            throw new IllegalStateException("RTN: отсутствует состояние вызова функции");
        }

        LispValue result = pop();

        d.pop();

        //возвращаем сохранённые регистры
        s = frame.stack();
        e = frame.environment();
        c = frame.control();

        //в стек
        s.push(result);
    }

    ///Форматирование списка значений
    private String formatValues(Iterable<LispValue> values) {

        //StringJoiner собирает строку с пробелами и скобками
        StringJoiner result = new StringJoiner(" ", "(", ")");

        for (LispValue value : values) {
            result.add(value.toString());
        }

        return result.toString();
    }

    ///Форматирование окружения E
    private String formatEnvironment(SecdEnvironment environment) {
        StringJoiner result = new StringJoiner(" ", "(", ")");

        SecdEnvironment current = environment;

        //перебираем подсписки окружения
        while (!current.isEmpty()) {

            //незаполненное окружение выводим как OMEGA
            result.add(current.isDummy() ? "OMEGA" : formatValues(current.getValues()));

            current = current.getParent();
        }

        return result.toString();
    }

    ///Форматирование списка команд C
    private String formatControl(List<Integer> control) {
        StringJoiner result = new StringJoiner(" ", "(", ")");

        //получаем текст команд по адресам в AST
        for (int address : control) {
            result.add(ast.restore(address));
        }

        return result.toString();
    }

    ///Форматирование сохранённых состояний D
    private String formatDump() {
        StringJoiner result = new StringJoiner(" ", "(", ")");

        for (DumpFrame frame : d) {

            //если состояние сохранено командой SEL, выводим C
            if (frame instanceof JoinFrame join) {
                result.add("(C=" + formatControl(join.control()) + ")");
            } else {

                //иначе это ReturnFrame, из которого получаем S, E и C
                ReturnFrame call = (ReturnFrame) frame;

                result.add("(S=" + formatValues(call.stack())
                        + " E=" + formatEnvironment(call.environment())
                        + " C=" + formatControl(call.control()) + ")");
            }
        }

        return result.toString();
    }

    private void printState(int step, String command) {
        System.out.println("\nШаг " + step + ": " + command);
        System.out.println("S = " + formatValues(s));
        System.out.println("E = " + formatEnvironment(e));
        System.out.println("C = " + formatControl(c));
        System.out.println("D = " + formatDump());
    }
}