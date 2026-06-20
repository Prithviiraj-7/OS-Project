import java.util.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.io.File;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);
        
        while (true) {
            System.out.print("$ ");
            String input = scanner.nextLine();
            
            if (input.equals("exit") || input.equals("exit 0")) {
                break;
            } else if (input.startsWith("echo ")) {
                System.out.println(input.substring(5));
            } else if (input.startsWith("type ")) {
                String cmd = input.substring(5);
                if (cmd.equals("echo") || cmd.equals("exit") || cmd.equals("type")) {
                    System.out.println(cmd + " is a shell builtin");
                } else {
                    boolean found = false;
                    String pathEnv = System.getenv("PATH");
                    if (pathEnv != null) {
                        String[] paths = pathEnv.split(File.pathSeparator);
                        for (String p : paths) {
                            Path filePath = Paths.get(p, cmd);
                            if (Files.isRegularFile(filePath) && Files.isExecutable(filePath)) {
                                System.out.println(cmd + " is " + filePath.toString());
                                found = true;
                                break;
                            }
                        }
                    }
                    if (!found) {
                        System.out.println(cmd + ": not found");
                    }
                }
            } else {
                System.out.println(input + ": command not found");
            }
        }
    }
}