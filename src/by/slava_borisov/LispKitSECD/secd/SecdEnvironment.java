package by.slava_borisov.LispKitSECD.secd;

import by.slava_borisov.LispKitSECD.model.LispValue;

import java.util.List;

public class SecdEnvironment {

    private static final SecdEnvironment EMPTY =
            new SecdEnvironment(List.of(), null);

    private List<LispValue> values;
    private final SecdEnvironment parent;

    private SecdEnvironment(
            List<LispValue> values,
            SecdEnvironment parent) {
        this.values = values;
        this.parent = parent;
    }

    public static SecdEnvironment empty() {
        return EMPTY;
    }

    public SecdEnvironment extend(List<LispValue> values) {
        return new SecdEnvironment(List.copyOf(values), this);
    }

    public SecdEnvironment dummy() {
        return new SecdEnvironment(null, this);
    }

    public boolean isEmpty() {
        return this == EMPTY;
    }

    public boolean isDummy() {
        return values == null;
    }

    public SecdEnvironment getParent() {
        return parent;
    }

    public List<LispValue> getValues() {
        if (isDummy()) {
            throw new IllegalStateException(
                    "Окружение не инициализировано");
        }

        return values;
    }

    public void fill(List<LispValue> values) {
        if (!isDummy()) {
            throw new IllegalStateException(
                    "Окружение уже инициализировано");
        }

        this.values = List.copyOf(values);
    }

    public LispValue lookup(int b, int m) {
        if (b < 0 || m < 0) {
            throw new IllegalArgumentException(
                    "Некорректные индексы окружения");
        }

        SecdEnvironment current = this;

        for (int i = 0; i < b; i++) {
            if (current.isEmpty()) {
                throw new IllegalArgumentException(
                        "Подсписок окружения не найден");
            }

            current = current.parent;
        }

        if (current.isEmpty()) {
            throw new IllegalArgumentException(
                    "Подсписок окружения не найден");
        }

        if (current.isDummy()) {
            throw new IllegalStateException(
                    "Окружение не инициализировано");
        }

        if (m >= current.values.size()) {
            throw new IllegalArgumentException(
                    "Переменная в окружении не найдена");
        }

        return current.values.get(m);
    }
}