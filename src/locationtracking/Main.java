package locationtracking;

import java.util.Scanner;

/** Console interface for the Distributed Location Tracking System. */
public class Main {

    private static final Scanner in = new Scanner(System.in);

    private static String ask(String prompt) {
        System.out.print(prompt);
        return in.hasNextLine() ? in.nextLine().trim() : "";
    }

    private static void menu() {
        System.out.println();
        System.out.println("===== Location Tracking System =====");
        System.out.println("1. Register device");
        System.out.println("2. Move device");
        System.out.println("3. Lookup: forwarding pointers");
        System.out.println("4. Lookup: home agent");
        System.out.println("5. Lookup: hierarchical");
        System.out.println("6. Broadcast search");
        System.out.println("7. Multicast search");
        System.out.println("8. Show location tree");
        System.out.println("9. Run scripted demo");
        System.out.println("T. Toggle forwarding-chain shortcut");
        System.out.println("0. Exit");
    }

    public static void main(String[] args) {
        LocationSystem sys = new LocationSystem();
        System.out.println("Networks: " + sys.networkNames() + "   Groups: Africa, Europe, World");
        while (true) {
            menu();
            String c = ask("Choice: ").toLowerCase();
            System.out.println();
            try {
                switch (c) {
                    case "1":
                        sys.register(ask("Device name: "), ask("Device address: "), ask("Home network: "));
                        break;
                    case "2":
                        sys.move(ask("Device name: "), ask("Destination network: "));
                        break;
                    case "3":
                        sys.lookupForwarding(ask("Device name: "), ask("Start network (old location): "));
                        break;
                    case "4":
                        sys.lookupHome(ask("Device name: "));
                        break;
                    case "5":
                        sys.lookupHierarchical(ask("Device name: "), ask("Client network: "));
                        break;
                    case "6":
                        sys.broadcast(ask("Device name: "));
                        break;
                    case "7":
                        sys.multicast(ask("Device name: "), ask("Group (Africa/Europe/World): "));
                        break;
                    case "8":
                        sys.showTree();
                        break;
                    case "9":
                        LocationSystem.demo();
                        break;
                    case "t":
                        System.out.println("Shortcut is now " + (sys.toggleShortcut() ? "ON" : "OFF"));
                        break;
                    case "0":
                        System.out.println("Goodbye.");
                        return;
                    default:
                        System.out.println("Invalid choice.");
                }
            } catch (IllegalArgumentException e) {
                System.out.println("Error: " + e.getMessage());
            }
        }
    }
}
