package by.slava_borisov.LispKitSECD.ast;

import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class Ast {

    public static final int NIL = -1;

    private final List<Cell> memory = new ArrayList<>();
    private final List<String> tokens = new ArrayList<>();
    private int tokenPosition;

    // Разбор введённой программы SECD и получение адреса корня AST
    public int parse(String input) {
        memory.clear();
        tokens.clear();
        tokenPosition = 0;

        tokenize(input);

        if (tokens.isEmpty()) {
            throw new IllegalArgumentException("Программа не введена");
        }

        int root = parseExpression();

        if (tokenPosition != tokens.size()) {
            throw new IllegalArgumentException("После программы обнаружены лишние элементы");
        }

        if (root == NIL || isAtom(root)) {
            throw new IllegalArgumentException("Ожидается непустой список команд SECD");
        }

        return root;
    }

    // Разделение введённой программы на отдельные токены
    private void tokenize(String input) {
        Matcher matcher = Pattern
                .compile("\\(|\\)|[^\\s()]+")
                .matcher(input);

        while (matcher.find()) {
            tokens.add(matcher.group());
        }
    }

    // Рекурсивный разбор выражений и построение структуры из атомов и CONS-ячеек
    private int parseExpression() {
        String token = tokens.get(tokenPosition++);

        if (token.equals(")")) {
            throw new IllegalArgumentException("Лишняя закрывающая скобка");
        }

        if (!token.equals("(")) {
            if (!token.matches("-?\\d+|[A-Za-z][A-Za-z0-9]*")) {
                throw new IllegalArgumentException("Недопустимый атом: " + token);
            }

            return createAtom(token);
        }

        List<Integer> elements = new ArrayList<>();

        while (tokenPosition < tokens.size()
                && !tokens.get(tokenPosition).equals(")")) {
            elements.add(parseExpression());
        }

        if (tokenPosition == tokens.size()) {
            throw new IllegalArgumentException("Отсутствует закрывающая скобка");
        }

        tokenPosition++;

        int list = NIL;

        for (int i = elements.size() - 1; i >= 0; i--) {
            list = createCons(elements.get(i), list);
        }

        return list;
    }


    private int createAtom(String value) {
        memory.add(new Cell(value, NIL, NIL));
        return memory.size() - 1;
    }


    private int createCons(int head, int tail) {
        memory.add(new Cell(null, head, tail));
        return memory.size() - 1;
    }

    // Проверка, является ли ячейка по указанному адресу атомом
    public boolean isAtom(int address) {
        return address != NIL && memory.get(address).isAtom();
    }

    public String getAtom(int address) {
        if (!isAtom(address)) {
            throw new IllegalArgumentException("Ожидался атом");
        }

        return memory.get(address).atom;
    }

    // Получение адресов всех элементов списка путём обхода CONS-ячеек
    public List<Integer> getElements(int address) {
        List<Integer> result = new ArrayList<>();
        int current = address;

        while (current != NIL) {
            if (isAtom(current)) {
                throw new IllegalArgumentException("Ожидался список");
            }

            Cell cell = memory.get(current);

            result.add(cell.head);
            current = cell.tail;
        }

        return result;
    }

    // Рекурсивное восстановление текстового представления выражения
    public String restore(int address) {
        if (address == NIL) {
            return "()";
        }

        if (isAtom(address)) {
            return getAtom(address);
        }

        StringJoiner joiner = new StringJoiner(" ", "(", ")");

        for (int element : getElements(address)) {
            joiner.add(restore(element));
        }

        return joiner.toString();
    }
}