package by.slava_borisov.LispKitSECD.model;

import by.slava_borisov.LispKitSECD.secd.SecdEnvironment;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;

public class LispValue {

    public enum Type {
        NUMBER,
        SYMBOL,
        CONS,
        FUNCTION,
        NIL
    }

    private final Type type;
    private final BigInteger number;
    private final String symbol;
    private final LispValue head;
    private final LispValue tail;
    private final int body;
    private final SecdEnvironment environment;

    private static final LispValue NIL_VALUE =
            new LispValue(
                    Type.NIL, null, null,
                    null, null, -1, null);

    private LispValue(
            Type type,
            BigInteger number,
            String symbol,
            LispValue head,
            LispValue tail,
            int body,
            SecdEnvironment environment) {
        this.type = type;
        this.number = number;
        this.symbol = symbol;
        this.head = head;
        this.tail = tail;
        this.body = body;
        this.environment = environment;
    }

    public static LispValue number(BigInteger value) {
        return new LispValue(
                Type.NUMBER, value, null,
                null, null, -1, null);
    }

    public static LispValue symbol(String value) {
        return new LispValue(
                Type.SYMBOL, null, value,
                null, null, -1, null);
    }

    public static LispValue cons(
            LispValue head,
            LispValue tail) {
        return new LispValue(
                Type.CONS, null, null,
                head, tail, -1, null);
    }

    public static LispValue function(
            int body,
            SecdEnvironment environment) {
        return new LispValue(
                Type.FUNCTION, null, null,
                null, null, body, environment);
    }

    public static LispValue nil() {
        return NIL_VALUE;
    }

    public Type getType() {
        return type;
    }

    public BigInteger getNumber() {
        return number;
    }

    public String getSymbol() {
        return symbol;
    }

    public LispValue getHead() {
        return head;
    }

    public LispValue getTail() {
        return tail;
    }

    public int getBody() {
        return body;
    }

    public SecdEnvironment getEnvironment() {
        return environment;
    }

    public boolean isNumber() {
        return type == Type.NUMBER;
    }

    public boolean isCons() {
        return type == Type.CONS;
    }

    public boolean isFunction() {
        return type == Type.FUNCTION;
    }

    public boolean isNil() {
        return type == Type.NIL;
    }

    public boolean isAtom() {
        return type != Type.CONS;
    }

    public List<LispValue> toList() {
        List<LispValue> result = new ArrayList<>();
        LispValue current = this;

        while (!current.isNil()) {
            if (!current.isCons()) {
                throw new IllegalArgumentException("Ожидался корректный список LispKit");
            }

            result.add(current.head);
            current = current.tail;
        }

        return result;
    }

    // Формирование строкового представления списка или точечной пары
    private String formatCons() {
        StringBuilder result = new StringBuilder("(");
        LispValue current = this;

        // Последовательный обход CONS-ячеек списка
        while (current.isCons()) {
            result.append(current.head);
            current = current.tail;

            if (current.isCons()) {
                result.append(" ");
            }
        }

        // Если хвост не является NIL, выводим точечную пару
        if (!current.isNil()) {
            result.append(" . ").append(current);
        }

        return result.append(")").toString();
    }

    @Override
    public String toString() {
        return switch (type) {
            case NUMBER -> number.toString();
            case SYMBOL -> symbol;
            case NIL -> "()";
            case CONS -> formatCons();
            case FUNCTION -> "<closure>";
        };
    }
}