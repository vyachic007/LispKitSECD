package by.slava_borisov.LispKitSECD.secd;

import by.slava_borisov.LispKitSECD.model.LispValue;

import java.util.Scanner;

public class SecdConsole {

    public static void main(String[] args) {
        Scanner scanner = new Scanner(System.in);

        SecdMachine machine = new SecdMachine();

        System.out.println("SECD-машина");
        System.out.println("Для выхода введите EXIT");

        while (true) {
            System.out.print("\nВведите программу SECD: ");

            if (!scanner.hasNextLine()) {
                break;
            }

            String input = scanner.nextLine().trim();

            if (input.equalsIgnoreCase("EXIT")) {
                break;
            }

            try {
                LispValue result = machine.execute(input);

                System.out.println("\nРезультат: " + result);
            } catch (IllegalArgumentException
                     | IllegalStateException
                     | ArithmeticException exception) {

                System.out.println(
                        "\nОшибка: " + exception.getMessage());
            }
        }

        scanner.close();
    }
}