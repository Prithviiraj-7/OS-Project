import java.io.*;
import java.nio.file.*;
import java.util.*;

public class Main {

    private static final Set<String> BUILTINS = Set.of(
            "echo", "exit", "type", "pwd", "cd"
    );

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            System.out.flush();

            if (!scanner.hasNextLine()) {
                break;
            }

            String line = scanner.nextLine().trim();

            if (line.isEmpty()) {
                continue;
            }

            List<String> stages = splitPipeline(line);
            String input = "";

            for (String stage : stages) {
                input = executeStage(stage.trim(), input);
            }

            if (!input.isEmpty()) {
                System.out.print(input);
            }
        }
    }

    private static List<String> splitPipeline(String line) {
        List<String> parts = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuote = false;

        for (char c : line.toCharArray()) {
            if (c == '"') {
                inQuote = !inQuote;
            }

            if (c == '|' && !inQuote) {
                parts.add(current.toString());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }

        parts.add(current.toString());
        return parts;
    }

    private static String executeStage(String command, String stdin) throws Exception {
        List<String> tokens = parseTokens(command);

        if (tokens.isEmpty()) {
            return "";
        }

        String cmd = tokens.get(0);

        if (BUILTINS.contains(cmd)) {
            return executeBuiltin(tokens, stdin);
        }

        return executeExternal(tokens, stdin);
    }

    private static String executeBuiltin(List<String> tokens, String stdin) {
        String cmd = tokens.get(0);

        switch (cmd) {
            case "echo":
                StringBuilder sb = new StringBuilder();
                for (int i = 1; i < tokens.size(); i++) {
                    if (i > 1) sb.append(" ");
                    sb.append(tokens.get(i));
                }
                return sb.append("\n").toString();

            case "type":
                if (tokens.size() < 2) return "";

                String target = tokens.get(1);

                if (BUILTINS.contains(target)) {
                    return target + " is a shell builtin\n";
                }

                String path = findExecutable(target);
                if (path != null) {
                    return target + " is " + path + "\n";
                }

                return target + ": not found\n";

            case "pwd":
                return System.getProperty("user.dir") + "\n";

            case "cd":
                return "";

            case "exit":
                System.exit(0);
        }

        return "";
    }

    private static String executeExternal(List<String> tokens, String stdin) throws Exception {
        ProcessBuilder pb = new ProcessBuilder(tokens);
        Process process = pb.start();

        if (!stdin.isEmpty()) {
            try (OutputStream os = process.getOutputStream()) {
                os.write(stdin.getBytes());
            }
        } else {
            process.getOutputStream().close();
        }

        String output;
        try (InputStream is = process.getInputStream()) {
            output = new String(is.readAllBytes());
        }

        process.waitFor();
        return output;
    }

    private static List<String> parseTokens(String command) {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuote = false;

        for (char c : command.toCharArray()) {
            if (c == '"') {
                inQuote = !inQuote;
            } else if (Character.isWhitespace(c) && !inQuote) {
                if (current.length() > 0) {
                    tokens.add(current.toString());
                    current.setLength(0);
                }
            } else {
                current.append(c);
            }
        }

        if (current.length() > 0) {
            tokens.add(current.toString());
        }

        return tokens;
    }

    private static String findExecutable(String command) {
        String pathEnv = System.getenv("PATH");
        if (pathEnv == null) return null;

        for (String dir : pathEnv.split(File.pathSeparator)) {
            Path path = Paths.get(dir, command);
            if (Files.isRegularFile(path) && Files.isExecutable(path)) {
                return path.toString();
            }
        }

        return null;
    }
}