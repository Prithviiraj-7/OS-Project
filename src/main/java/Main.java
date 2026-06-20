import java.io.*;
import java.util.*;

public class Main {
    static final Set<String> BUILTINS = new HashSet<>(Arrays.asList("exit", "echo", "type", "pwd", "cd"));
    static String currentDir = System.getProperty("user.dir");

    public static void main(String[] args) throws Exception {
        BufferedReader reader = new BufferedReader(new InputStreamReader(System.in));
        while (true) {
            System.out.print("$ ");
            String line = reader.readLine();
            if (line == null) break;
            if (line.trim().isEmpty()) continue;
            List<String> tokens = tokenize(line);
            if (tokens.isEmpty()) continue;
            List<List<String>> stages = splitPipes(tokens);
            runPipeline(stages);
        }
    }

    static List<String> tokenize(String line) {
        List<String> tokens = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inSingle = false, inDouble = false;
        boolean hasToken = false;
        int i = 0, n = line.length();
        while (i < n) {
            char c = line.charAt(i);
            if (inSingle) {
                if (c == '\'') inSingle = false; else cur.append(c);
                i++; continue;
            }
            if (inDouble) {
                if (c == '"') inDouble = false;
                else if (c == '\\' && i + 1 < n && "\\$\"`\n".indexOf(line.charAt(i + 1)) >= 0) {
                    cur.append(line.charAt(i + 1)); i++;
                } else cur.append(c);
                i++; continue;
            }
            if (c == '\'') { inSingle = true; hasToken = true; i++; continue; }
            if (c == '"') { inDouble = true; hasToken = true; i++; continue; }
            if (c == '\\') {
                if (i + 1 < n) { cur.append(line.charAt(i + 1)); i += 2; hasToken = true; }
                else i++;
                continue;
            }
            if (c == ' ' || c == '\t') {
                if (hasToken || cur.length() > 0) { tokens.add(cur.toString()); cur.setLength(0); hasToken = false; }
                i++; continue;
            }
            if (c == '|') {
                if (hasToken || cur.length() > 0) { tokens.add(cur.toString()); cur.setLength(0); hasToken = false; }
                tokens.add("|"); i++; continue;
            }
            if (c == '>') {
                if (hasToken || cur.length() > 0) { tokens.add(cur.toString()); cur.setLength(0); hasToken = false; }
                if (i + 1 < n && line.charAt(i + 1) == '>') { tokens.add(">>"); i += 2; }
                else { tokens.add(">"); i++; }
                continue;
            }
            cur.append(c); hasToken = true; i++;
        }
        if (hasToken || cur.length() > 0) tokens.add(cur.toString());
        return mergeRedirNumbers(tokens);
    }

    static List<String> mergeRedirNumbers(List<String> tokens) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < tokens.size(); i++) {
            String t = tokens.get(i);
            if ((t.equals("1") || t.equals("2")) && i + 1 < tokens.size()
                    && (tokens.get(i + 1).equals(">") || tokens.get(i + 1).equals(">>"))) {
                out.add(t + tokens.get(i + 1)); i++;
            } else out.add(t);
        }
        return out;
    }

    static List<List<String>> splitPipes(List<String> tokens) {
        List<List<String>> stages = new ArrayList<>();
        List<String> cur = new ArrayList<>();
        for (String t : tokens) {
            if (t.equals("|")) { stages.add(cur); cur = new ArrayList<>(); }
            else cur.add(t);
        }
        stages.add(cur);
        return stages;
    }

    static class Stage {
        List<String> args = new ArrayList<>();
        String outFile, errFile;
        boolean appendOut, appendErr;
    }

    static Stage parseStage(List<String> tokens) {
        Stage s = new Stage();
        for (int i = 0; i < tokens.size(); i++) {
            String t = tokens.get(i);
            if (t.equals(">") || t.equals("1>")) { s.outFile = tokens.get(++i); s.appendOut = false; }
            else if (t.equals(">>") || t.equals("1>>")) { s.outFile = tokens.get(++i); s.appendOut = true; }
            else if (t.equals("2>")) { s.errFile = tokens.get(++i); s.appendErr = false; }
            else if (t.equals("2>>")) { s.errFile = tokens.get(++i); s.appendErr = true; }
            else s.args.add(t);
        }
        return s;
    }

    static void runPipeline(List<List<String>> rawStages) throws Exception {
        int n = rawStages.size();
        List<Stage> stages = new ArrayList<>();
        for (List<String> raw : rawStages) stages.add(parseStage(raw));

        PipedInputStream[] pis = new PipedInputStream[n - 1];
        PipedOutputStream[] pos = new PipedOutputStream[n - 1];
        for (int i = 0; i < n - 1; i++) {
            pos[i] = new PipedOutputStream();
            pis[i] = new PipedInputStream(pos[i]);
        }

        List<Process> processes = new ArrayList<>();
        List<Thread> threads = new ArrayList<>();

        for (int i = 0; i < n; i++) {
            Stage stage = stages.get(i);
            if (stage.args.isEmpty()) continue;
            String cmd = stage.args.get(0);
            boolean isBuiltin = BUILTINS.contains(cmd);

            InputStream stageIn = (i == 0) ? null : pis[i - 1];
            OutputStream pipedOut = (i == n - 1) ? null : pos[i];

            if (isBuiltin) {
                InputStream finalIn = (stageIn == null) ? System.in : stageIn;
                FileOutputStream outFOS = null, errFOS = null;
                OutputStream finalOut;
                OutputStream finalErr;
                if (stage.outFile != null) { outFOS = new FileOutputStream(stage.outFile, stage.appendOut); finalOut = outFOS; }
                else finalOut = (pipedOut == null) ? System.out : pipedOut;
                if (stage.errFile != null) { errFOS = new FileOutputStream(stage.errFile, stage.appendErr); finalErr = errFOS; }
                else finalErr = System.err;

                final OutputStream outRef = finalOut;
                final OutputStream errRef = finalErr;
                final InputStream inRef = finalIn;
                final OutputStream closeOut = pipedOut;
                final InputStream closeIn = stageIn;
                final FileOutputStream outFOSRef = outFOS;
                final FileOutputStream errFOSRef = errFOS;
                final List<String> stageArgs = stage.args;

                Thread t = new Thread(() -> {
                    try {
                        runBuiltin(stageArgs, inRef, outRef, errRef);
                    } finally {
                        try { outRef.flush(); } catch (IOException ignored) {}
                        if (closeIn != null) {
                            try {
                                byte[] buf = new byte[4096];
                                while (closeIn.read(buf) != -1) {}
                            } catch (IOException ignored) {}
                            try { closeIn.close(); } catch (IOException ignored) {}
                        }
                        if (closeOut != null) { try { closeOut.close(); } catch (IOException ignored) {} }
                        if (outFOSRef != null) { try { outFOSRef.close(); } catch (IOException ignored) {} }
                        if (errFOSRef != null) { try { errFOSRef.close(); } catch (IOException ignored) {} }
                    }
                });
                threads.add(t);
                t.start();
            } else {
                ProcessBuilder pb = new ProcessBuilder(stage.args);
                pb.directory(new File(currentDir));
                pb.redirectInput(stageIn == null ? ProcessBuilder.Redirect.INHERIT : ProcessBuilder.Redirect.PIPE);
                if (stage.outFile != null) {
                    File f = new File(stage.outFile);
                    pb.redirectOutput(stage.appendOut ? ProcessBuilder.Redirect.appendTo(f) : ProcessBuilder.Redirect.to(f));
                } else {
                    pb.redirectOutput(pipedOut == null ? ProcessBuilder.Redirect.INHERIT : ProcessBuilder.Redirect.PIPE);
                }
                if (stage.errFile != null) {
                    File f = new File(stage.errFile);
                    pb.redirectError(stage.appendErr ? ProcessBuilder.Redirect.appendTo(f) : ProcessBuilder.Redirect.to(f));
                } else {
                    pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                }

                Process proc;
                try {
                    proc = pb.start();
                } catch (IOException e) {
                    System.err.println(cmd + ": command not found");
                    if (pipedOut != null) try { pipedOut.close(); } catch (IOException ignored) {}
                    if (stageIn != null) try { stageIn.close(); } catch (IOException ignored) {}
                    continue;
                }
                processes.add(proc);

                if (stageIn != null) {
                    final InputStream inFinal = stageIn;
                    final OutputStream procOut = proc.getOutputStream();
                    Thread t = new Thread(() -> {
                        try { copyStream(inFinal, procOut); } catch (IOException ignored) {}
                        finally {
                            try { procOut.close(); } catch (IOException ignored) {}
                            try { inFinal.close(); } catch (IOException ignored) {}
                        }
                    });
                    threads.add(t);
                    t.start();
                }
                if (pipedOut != null) {
                    final InputStream procIn = proc.getInputStream();
                    final OutputStream outFinal = pipedOut;
                    Thread t = new Thread(() -> {
                        try { copyStream(procIn, outFinal); } catch (IOException ignored) {}
                        finally {
                            try { outFinal.close(); } catch (IOException ignored) {}
                            try { procIn.close(); } catch (IOException ignored) {}
                        }
                    });
                    threads.add(t);
                    t.start();
                }
            }
        }

        for (Process p : processes) p.waitFor();
        for (Thread t : threads) t.join();
    }

    static void copyStream(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[4096];
        int len;
        while ((len = in.read(buf)) != -1) out.write(buf, 0, len);
        out.flush();
    }

    static void runBuiltin(List<String> args, InputStream in, OutputStream out, OutputStream err) {
        String cmd = args.get(0);
        PrintStream pout = new PrintStream(out, true);
        PrintStream perr = new PrintStream(err, true);
        switch (cmd) {
            case "exit": {
                pout.flush();
                System.exit(args.size() > 1 ? Integer.parseInt(args.get(1)) : 0);
                break;
            }
            case "echo": {
                StringBuilder sb = new StringBuilder();
                for (int i = 1; i < args.size(); i++) {
                    if (i > 1) sb.append(' ');
                    sb.append(args.get(i));
                }
                pout.println(sb.toString());
                break;
            }
            case "pwd": {
                pout.println(currentDir);
                break;
            }
            case "cd": {
                String home = System.getenv("HOME");
                if (home == null) home = System.getProperty("user.home");
                String target = args.size() > 1 ? args.get(1) : home;
                if (target.equals("~")) target = home;
                else if (target.startsWith("~/")) target = home + target.substring(1);
                File f = target.startsWith("/") ? new File(target) : new File(currentDir, target);
                try {
                    String newPath = f.getCanonicalPath();
                    if (new File(newPath).isDirectory()) currentDir = newPath;
                    else perr.println("cd: " + target + ": No such file or directory");
                } catch (IOException e) {
                    perr.println("cd: " + target + ": No such file or directory");
                }
                break;
            }
            case "type": {
                if (args.size() < 2) break;
                String name = args.get(1);
                if (BUILTINS.contains(name)) pout.println(name + " is a shell builtin");
                else {
                    String exec = findExecutable(name);
                    if (exec != null) pout.println(name + " is " + exec);
                    else pout.println(name + ": not found");
                }
                break;
            }
            default:
                break;
        }
        pout.flush();
        perr.flush();
    }

    static String findExecutable(String name) {
        if (name.contains("/")) {
            File f = new File(name);
            return (f.isFile() && f.canExecute()) ? f.getAbsolutePath() : null;
        }
        String path = System.getenv("PATH");
        if (path == null) return null;
        for (String dir : path.split(File.pathSeparator)) {
            File f = new File(dir, name);
            if (f.isFile() && f.canExecute()) return f.getAbsolutePath();
        }
        return null;
    }
}