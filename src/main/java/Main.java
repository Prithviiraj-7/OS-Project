import java.util.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.io.File;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);
        String currentDirectory = Paths.get("").toAbsolutePath().normalize().toString();
        
        while (true) {
            System.out.print("$ ");
            String input = scanner.nextLine();
            
            if (input.isEmpty()) {
                continue;
            }
            
            List<String> parts = parseInput(input);
            if (parts.isEmpty()) {
                continue;
            }
            
            String command = parts.get(0);
            
            if (command.equals("exit")) {
                break;
            } else if (command.equals("echo")) {
                System.out.println(String.join(" ", parts.subList(1, parts.size())));
            } else if (command.equals("pwd")) {
                System.out.println(currentDirectory);
            } else if (command.equals("cd")) {
                if (parts.size() > 1) {
                    String targetDir = parts.get(1);
                    String originalTarget = targetDir;
                    
                    if (targetDir.equals("~")) {
                        targetDir = System.getenv("HOME");
                    } else if (targetDir.startsWith("~/")) {
                        targetDir = System.getenv("HOME") + targetDir.substring(1);
                    }
                    
                    Path resolvedPath = Paths.get(currentDirectory).resolve(targetDir).normalize();
                    
                    if (Files.exists(resolvedPath) && Files.isDirectory(resolvedPath)) {
                        currentDirectory = resolvedPath.toString();
                    } else {
                        System.out.println("cd: " + originalTarget + ": No such file or directory");
                    }
                }
            } else if (command.equals("type")) {
                if (parts.size() > 1) {
                    String cmd = parts.get(1);
                    if (cmd.equals("echo") || cmd.equals("exit") || cmd.equals("type") || cmd.equals("pwd") || cmd.equals("cd")) {
                        System.out.println(cmd + " is a shell builtin");
                    } else {
                        String path = getPath(cmd);
                        if (path != null) {
                            System.out.println(cmd + " is " + path);
                        } else {
                            System.out.println(cmd + ": not found");
                        }
                    }
                }
            } else {
                String path = getPath(command);
                if (path != null) {
                    ProcessBuilder pb = new ProcessBuilder(parts);
                    pb.directory(new File(currentDirectory));
                    pb.inheritIO();
                    Process process = pb.start();
                    process.waitFor();
                } else {
                    System.out.println(command + ": command not found");
                }
            }
        }
    }
    
    private static List<String> parseInput(String input) {
        List<String> args = new ArrayList<>();
        StringBuilder currentArg = new StringBuilder();
        boolean inSingleQuote = false;
        boolean inDoubleQuote = false;
        boolean inArg = false;

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);

            if (c == '\\') {
                if (inSingleQuote) {
                    currentArg.append(c);
                    inArg = true;
                } else if (inDoubleQuote) {
                    if (i + 1 < input.length()) {
                        char next = input.charAt(i + 1);
                        if (next == '\\' || next == '$' || next == '"' || next == '\n' || next == '`') {
                            currentArg.append(next);
                            i++;
                        } else {
                            currentArg.append('\\');
                        }
                    } else {
                        currentArg.append('\\');
                    }
                    inArg = true;
                } else {
                    if (i + 1 < input.length()) {
                        currentArg.append(input.charAt(i + 1));
                        i++;
                    }
                    inArg = true;
                }
            } else if (c == '\'' && !inDoubleQuote) {
                inSingleQuote = !inSingleQuote;
                inArg = true; 
            } else if (c == '"' && !inSingleQuote) {
                inDoubleQuote = !inDoubleQuote;
                inArg = true;
            } else if (c == ' ' && !inSingleQuote && !inDoubleQuote) {
                if (inArg) {
                    args.add(currentArg.toString());
                    currentArg.setLength(0);
                    inArg = false;
                }
            } else {
                currentArg.append(c);
                inArg = true;
            }
        }

        if (inArg) {
            args.add(currentArg.toString());
        }

        return args;
    }
    
    private static String getPath(String cmd) {
        String pathEnv = System.getenv("PATH");
        if (pathEnv != null) {
            String[] paths = pathEnv.split(File.pathSeparator);
            for (String p : paths) {
                Path filePath = Paths.get(p, cmd);
                if (Files.isRegularFile(filePath) && Files.isExecutable(filePath)) {
                    return filePath.toString();
                }
            }
        }
        return null;
    }
}