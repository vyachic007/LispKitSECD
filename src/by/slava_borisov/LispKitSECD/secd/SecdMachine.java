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

    private Deque<LispValue> s;
    private SecdEnvironment e;
    private List<Integer> c;
    private Deque<DumpFrame> d;

    private interface DumpFrame {
    }

    private record JoinFrame(
            List<Integer> control
    ) implements DumpFrame {
    }

    private record ReturnFrame(
            Deque<LispValue> stack,
            SecdEnvironment environment,
            List<Integer> control
    ) implements DumpFrame {
    }

    public LispValue execute(String input) {
        int root = ast.parse(input);

        s = new ArrayDeque<>();
        e = SecdEnvironment.empty();
        c = ast.getElements(root);
        d = new ArrayDeque<>();

        int step = 0;

        printState(step, "Начальное состояние");

        while (!c.isEmpty()) {
            String command = ast.getAtom(c.get(0))
                    .toUpperCase(Locale.ROOT);

            if (command.equals("STOP")) {
                if (s.isEmpty()) {
                    throw new IllegalStateException(
                            "STOP: стек не содержит результата");
                }

                printState(++step, command);

                return s.peek();
            }

            c = c.subList(1, c.size());

            switch (command) {
                case "LDC" -> s.push(readValue(nextOperand()));

                case "LD" -> loadVariable();

                case "ADD" -> arithmetic(BigInteger::add);
                case "SUB" -> arithmetic(BigInteger::subtract);
                case "MUL" -> arithmetic(BigInteger::multiply);

                case "DIVE" -> arithmetic(
                        (a, b) -> a.divide(nonZero(b)));

                case "REM" -> arithmetic(
                        (a, b) -> a.remainder(nonZero(b)));

                case "EQ" -> {
                    LispValue right = pop();
                    LispValue left = pop();

                    s.push(booleanValue(equal(left, right)));
                }

                case "LEQ" -> {
                    BigInteger right = requireNumber(pop());
                    BigInteger left = requireNumber(pop());

                    s.push(booleanValue(
                            left.compareTo(right) <= 0));
                }

                case "CONS" -> {
                    LispValue head = pop();
                    LispValue tail = pop();

                    s.push(LispValue.cons(head, tail));
                }

                case "CAR" -> s.push(requireCons(pop()).getHead());

                case "CDR" -> s.push(requireCons(pop()).getTail());

                case "ATOM" -> s.push(
                        booleanValue(pop().isAtom()));

                case "SEL" -> select();
                case "JOIN" -> join();

                case "LDF" -> loadFunction();

                case "AP" -> apply(false);
                case "RTN" -> returnFromFunction();

                case "DUM" -> e = e.dummy();

                case "RAP" -> apply(true);

                default -> throw new IllegalArgumentException(
                        "Неизвестная команда SECD: " + command);
            }

            printState(++step, command);
        }

        throw new IllegalStateException(
                "Программа завершилась без команды STOP");
    }

    private int nextOperand() {
        if (c.isEmpty()) {
            throw new IllegalArgumentException(
                    "Отсутствует операнд команды");
        }

        int operand = c.get(0);

        c = c.subList(1, c.size());

        return operand;
    }

    private LispValue pop() {
        if (s.isEmpty()) {
            throw new IllegalStateException(
                    "Недостаточно значений в стеке S");
        }

        return s.pop();
    }

    private LispValue readValue(int address) {
        if (address == Ast.NIL) {
            return LispValue.nil();
        }

        if (ast.isAtom(address)) {
            String value = ast.getAtom(address);

            if (value.equalsIgnoreCase("NIL")) {
                return LispValue.nil();
            }

            if (value.matches("-?\\d+")) {
                return LispValue.number(new BigInteger(value));
            }

            if (value.equalsIgnoreCase("T")
                    || value.equalsIgnoreCase("F")) {
                return LispValue.symbol(
                        value.toUpperCase(Locale.ROOT));
            }

            return LispValue.symbol(value);
        }

        List<Integer> elements = ast.getElements(address);

        LispValue result = LispValue.nil();

        for (int i = elements.size() - 1; i >= 0; i--) {
            result = LispValue.cons(
                    readValue(elements.get(i)),
                    result);
        }

        return result;
    }

    private void loadVariable() {
        List<Integer> indexes =
                ast.getElements(nextOperand());

        if (indexes.size() != 2) {
            throw new IllegalArgumentException(
                    "LD: ожидается индексная пара (b m)");
        }

        int b = readIndex(indexes.get(0));
        int m = readIndex(indexes.get(1));

        s.push(e.lookup(b, m));
    }

    private int readIndex(int address) {
        try {
            return Integer.parseInt(ast.getAtom(address));
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(
                    "LD: индексы должны быть целыми числами");
        }
    }

    private void arithmetic(
            BiFunction<BigInteger, BigInteger, BigInteger> operation) {

        BigInteger right = requireNumber(pop());
        BigInteger left = requireNumber(pop());

        s.push(LispValue.number(
                operation.apply(left, right)));
    }

    private BigInteger requireNumber(LispValue value) {
        if (!value.isNumber()) {
            throw new IllegalArgumentException(
                    "Ожидалось число, получено: " + value);
        }

        return value.getNumber();
    }

    private BigInteger nonZero(BigInteger value) {
        if (value.signum() == 0) {
            throw new ArithmeticException(
                    "Деление на ноль");
        }

        return value;
    }

    private LispValue requireCons(LispValue value) {
        if (!value.isCons()) {
            throw new IllegalArgumentException(
                    "Ожидалась CONS-ячейка, получено: " + value);
        }

        return value;
    }

    private LispValue booleanValue(boolean value) {
        return LispValue.symbol(value ? "T" : "F");
    }

    private boolean equal(LispValue first, LispValue second) {
        if (first.getType() != second.getType()) {
            return false;
        }

        return switch (first.getType()) {
            case NUMBER -> first.getNumber()
                    .equals(second.getNumber());

            case SYMBOL -> first.getSymbol()
                    .equals(second.getSymbol());

            case NIL -> true;

            case CONS -> equal(
                    first.getHead(), second.getHead())
                    && equal(
                    first.getTail(), second.getTail());

            case FUNCTION -> first == second;
        };
    }

    private void select() {
        List<Integer> trueBranch =
                ast.getElements(nextOperand());

        List<Integer> falseBranch =
                ast.getElements(nextOperand());

        LispValue condition = pop();

        if (condition.getType() != LispValue.Type.SYMBOL
                || (!condition.getSymbol().equals("T")
                && !condition.getSymbol().equals("F"))) {
            throw new IllegalArgumentException(
                    "SEL: условие должно быть T или F");
        }

        d.push(new JoinFrame(c));

        c = condition.getSymbol().equals("T")
                ? trueBranch
                : falseBranch;
    }

    private void join() {
        if (!(d.peek() instanceof JoinFrame frame)) {
            throw new IllegalStateException(
                    "JOIN: отсутствует сохранённое состояние SEL");
        }

        d.pop();

        c = frame.control();
    }

    private void loadFunction() {
        int body = nextOperand();

        if (ast.isAtom(body)) {
            throw new IllegalArgumentException(
                    "LDF: ожидается список команд");
        }

        s.push(LispValue.function(body, e));
    }

    private void apply(boolean recursive) {
        LispValue closure = pop();

        if (!closure.isFunction()) {
            throw new IllegalArgumentException(
                    "Ожидалось замыкание функции");
        }

        List<LispValue> arguments = pop().toList();

        List<Integer> body =
                ast.getElements(closure.getBody());

        SecdEnvironment closureEnvironment =
                closure.getEnvironment();

        if (recursive) {
            if (closureEnvironment != e) {
                throw new IllegalStateException(
                        "RAP: несовпадение рекурсивных окружений");
            }

            closureEnvironment.fill(arguments);

            d.push(new ReturnFrame(
                    s, e.getParent(), c));

            e = closureEnvironment;
        } else {
            d.push(new ReturnFrame(s, e, c));

            e = closureEnvironment.extend(arguments);
        }

        s = new ArrayDeque<>();

        c = body;
    }

    private void returnFromFunction() {
        if (!(d.peek() instanceof ReturnFrame frame)) {
            throw new IllegalStateException(
                    "RTN: отсутствует состояние вызова функции");
        }

        LispValue result = pop();

        d.pop();

        s = frame.stack();
        e = frame.environment();
        c = frame.control();

        s.push(result);
    }

    private String formatValues(Iterable<LispValue> values) {
        StringJoiner result =
                new StringJoiner(" ", "(", ")");

        for (LispValue value : values) {
            result.add(value.toString());
        }

        return result.toString();
    }

    private String formatEnvironment(
            SecdEnvironment environment) {

        StringJoiner result =
                new StringJoiner(" ", "(", ")");

        SecdEnvironment current = environment;

        while (!current.isEmpty()) {
            result.add(current.isDummy()
                    ? "OMEGA"
                    : formatValues(current.getValues()));

            current = current.getParent();
        }

        return result.toString();
    }

    private String formatControl(List<Integer> control) {
        StringJoiner result =
                new StringJoiner(" ", "(", ")");

        for (int address : control) {
            result.add(ast.restore(address));
        }

        return result.toString();
    }

    private String formatDump() {
        StringJoiner result =
                new StringJoiner(" ", "(", ")");

        for (DumpFrame frame : d) {
            if (frame instanceof JoinFrame join) {
                result.add("(C="
                        + formatControl(join.control())
                        + ")");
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

    private void printState(int step, String command) {
        System.out.println("\nШаг " + step + ": " + command);
        System.out.println("S = " + formatValues(s));
        System.out.println("E = " + formatEnvironment(e));
        System.out.println("C = " + formatControl(c));
        System.out.println("D = " + formatDump());
    }
}