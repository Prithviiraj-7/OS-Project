import java.util.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.io.File;

public class Main {
    
    static class Job {
        int id;
        long pid;
        String command;
        Process process;
        int seq;
    }
    
    static List<Job> backgroundJobs = new ArrayList<>();
    static int jobSequence = 0;

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);
        String currentDirectory = Paths.get("").toAbsolutePath().normalize().toString();
        
        while (true) {
            if (!backgroundJobs.isEmpty()) {
                try {
                    Thread.sleep(75);
                } catch (InterruptedException e) {
                }
            }
            
            checkAndReapJobs(false, null, false);
            
            System.out.print("$ ");
            
            if (!scanner.hasNextLine()) {
                break;
            }
            String input = scanner.nextLine();
            
            if (input.trim().isEmpty()) {
                continue;
            }
            
            List<String> parts = parseInput(input);
            if (parts.isEmpty()) {
                continue;
            }
            
            boolean runInBackground = false;
            if (parts.get(parts.size() - 1).equals("&")) {
                runInBackground = true;
                parts.remove(parts.size() - 1);
            }
            
            if (parts.isEmpty()) continue;
            
            String stdoutFile = null;
            String stderrFile = null;
            boolean appendStdout = false;
            boolean appendStderr = false;
            int jIdx = 0;
            
            while (jIdx < parts.size() - 1) {
                String token = parts.get(jIdx);
                if (token.equals(">") || token.equals("1>")) {
                    stdoutFile = parts.get(jIdx + 1);
                    appendStdout = false;
                    parts.remove(jIdx + 1);
                    parts.remove(jIdx);
                } else if (token.equals(">>") || token.equals("1>>")) {
                    stdoutFile = parts.get(jIdx + 1);
                    appendStdout = true;
                    parts.remove(jIdx + 1);
                    parts.remove(jIdx);
                } else if (token.equals("2>")) {
                    stderrFile = parts.get(jIdx + 1);
                    appendStderr = false;
                    parts.remove(jIdx + 1);
                    parts.remove(jIdx);
                } else if (token.equals("2>>")) {
                    stderrFile = parts.get(jIdx + 1);
                    appendStderr = true;
                    parts.remove(jIdx + 1);
                    parts.remove(jIdx);
                } else {
                    jIdx++;
                }
            }
            
            if (parts.isEmpty()) continue;

            List<List<String>> pipeline = new ArrayList<>();
            List<String> currentCmd = new ArrayList<>();
            for (String part : parts) {
                if (part.equals("|")) {
                    pipeline.add(currentCmd);
                    currentCmd = new ArrayList<>();
                } else {
                    currentCmd.add(part);
                }
            }
            pipeline.add(currentCmd);
            
            if (pipeline.size() > 1) {
                boolean abort = false;
                List<ProcessBuilder> pbs = new ArrayList<>();
                
                for (int pIdx = 0; pIdx < pipeline.size(); pIdx++) {
                    List<String> cmdParts = pipeline.get(pIdx);
                    if (cmdParts.isEmpty()) {
                        abort = true;
                        break;
                    }
                    String cmd = cmdParts.get(0);
                    String path = getPath(cmd);
                    if (path == null) {
                        System.out.println(cmd + ": command not found");
                        abort = true;
                        break;
                    }
                    
                    ProcessBuilder pb = new ProcessBuilder(cmdParts);
                    pb.directory(new File(currentDirectory));
                    
                    if (pIdx == 0) {
                        pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
                    }
                    
                    if (pIdx == pipeline.size() - 1) {
                        if (stdoutFile != null) {
                            File out = new File(stdoutFile);
                            if (out.getParentFile() != null) out.getParentFile().mkdirs();
                            if (appendStdout) {
                                pb.redirectOutput(ProcessBuilder.Redirect.appendTo(out));
                            } else {
                                pb.redirectOutput(out);
                            }
                        } else {
                            pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                        }
                        
                        if (stderrFile != null) {
                            File err = new File(stderrFile);
                            if (err.getParentFile() != null) err.getParentFile().mkdirs();
                            if (appendStderr) {
                                pb.redirectError(ProcessBuilder.Redirect.appendTo(err));
                            } else {
                                pb.redirectError(err);
                            }
                        } else {
                            pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                        }
                    } else {
                        pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                    }
                    
                    pbs.add(pb);
                }
                
                if (!abort) {
                    try {
                        List<Process> processes = ProcessBuilder.startPipeline(pbs);
                        Process lastProcess = processes.get(processes.size() - 1);
                        
                        if (runInBackground) {
                            Job job = new Job();
                            int newId = 1;
                            if (!backgroundJobs.isEmpty()) {
                                int maxId = 0;
                                for (Job j : backgroundJobs) {
                                    if (j.id > maxId) {
                                        maxId = j.id;
                                    }
                                }
                                newId = maxId + 1;
                            }
                            
                            job.id = newId;
                            job.pid = lastProcess.pid();
                            job.command = input.trim();
                            job.process = lastProcess;
                            job.seq = jobSequence++;
                            
                            int insertIdx = 0;
                            while (insertIdx < backgroundJobs.size() && backgroundJobs.get(insertIdx).id < job.id) {
                                insertIdx++;
                            }
                            backgroundJobs.add(insertIdx, job);
                            
                            System.out.println("[" + job.id + "] " + lastProcess.pid());
                        } else {
                            for (Process p : processes) {
                                p.waitFor();
                            }
                        }
                    } catch (Exception e) {
                        System.out.println(e.getMessage());
                    }
                }
                continue;
            }
            
            String command = parts.get(0);
            boolean isBuiltin = command.equals("exit") || command.equals("echo") || command.equals("pwd") || command.equals("cd") || command.equals("type") || command.equals("jobs");
            
            if (isBuiltin && stderrFile != null) {
                try {
                    File errFile = new File(stderrFile);
                    if (errFile.getParentFile() != null) errFile.getParentFile().mkdirs();
                    if (appendStderr) {
                        Files.write(errFile.toPath(), new byte[0], StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                    } else {
                        Files.write(errFile.toPath(), new byte[0]);
                    }
                } catch (Exception e) {
                    System.out.println(e.getMessage());
                }
            }
            
            if (command.equals("exit")) {
                break;
            } else if (command.equals("echo")) {
                printOut(String.join(" ", parts.subList(1, parts.size())), stdoutFile, appendStdout);
            } else if (command.equals("pwd")) {
                printOut(currentDirectory, stdoutFile, appendStdout);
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
                    if (cmd.equals("echo") || cmd.equals("exit") || cmd.equals("type") || cmd.equals("pwd") || cmd.equals("cd") || cmd.equals("jobs")) {
                        printOut(cmd + " is a shell builtin", stdoutFile, appendStdout);
                    } else {
                        String path = getPath(cmd);
                        if (path != null) {
                            printOut(cmd + " is " + path, stdoutFile, appendStdout);
                        } else {
                            System.out.println(cmd + ": not found");
                        }
                    }
                }
            } else if (command.equals("jobs")) {
                checkAndReapJobs(true, stdoutFile, appendStdout);
            } else {
                String path = getPath(command);
                if (path != null) {
                    ProcessBuilder pb = new ProcessBuilder(parts);
                    pb.directory(new File(currentDirectory));
                    
                    if (stdoutFile != null) {
                        File out = new File(stdoutFile);
                        if (out.getParentFile() != null) {
                            out.getParentFile().mkdirs();
                        }
                        if (appendStdout) {
                            pb.redirectOutput(ProcessBuilder.Redirect.appendTo(out));
                        } else {
                            pb.redirectOutput(out);
                        }
                    } else {
                        pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                    }
                    
                    if (stderrFile != null) {
                        File err = new File(stderrFile);
                        if (err.getParentFile() != null) {
                            err.getParentFile().mkdirs();
                        }
                        if (appendStderr) {
                            pb.redirectError(ProcessBuilder.Redirect.appendTo(err));
                        } else {
                            pb.redirectError(err);
                        }
                    } else {
                        pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                    }
                    
                    pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
                    
                    try {
                        Process process = pb.start();
                        if (runInBackground) {
                            Job job = new Job();
                            int newId = 1;
                            if (!backgroundJobs.isEmpty()) {
                                int maxId = 0;
                                for (Job j : backgroundJobs) {
                                    if (j.id > maxId) {
                                        maxId = j.id;
                                    }
                                }
                                newId = maxId + 1;
                            }
                            job.id = newId;
                            job.pid = process.pid();
                            job.command = input.trim();
                            job.process = process;
                            job.seq = jobSequence++;
                            int insertIdx = 0;
                            while (insertIdx < backgroundJobs.size() && backgroundJobs.get(insertIdx).id < job.id) {
                                insertIdx++;
                            }
                            backgroundJobs.add(insertIdx, job);
                            System.out.println("[" + job.id + "] " + process.pid());
                        } else {
                            process.waitFor();
                        }
                    } catch (Exception e) {
                        System.out.println(e.getMessage());
                    }
                } else {
                    System.out.println(command + ": command not found");
                }
            }
        }
    }
    
    private static void checkAndReapJobs(boolean printAlive, String stdoutFile, boolean appendStdout) {
        if (backgroundJobs.isEmpty()) return;
        
        Job plusJob = null;
        Job minusJob = null;
        
        for (Job j : backgroundJobs) {
            if (plusJob == null || j.seq > plusJob.seq) {
                plusJob = j;
            }
        }
        
        for (Job j : backgroundJobs) {
            if (j != plusJob && (minusJob == null || j.seq > minusJob.seq)) {
                minusJob = j;
            }
        }
        
        List<Job> jobsToKeep = new ArrayList<>();
        List<String> jobLines = new ArrayList<>();
        
        for (Job job : backgroundJobs) {
            String marker = " ";
            if (job == plusJob) {
                marker = "+";
            } else if (job == minusJob) {
                marker = "-";
            }
            
            if (job.process.isAlive()) {
                if (printAlive) {
                    jobLines.add("[" + job.id + "]" + marker + "  Running                 " + job.command);
                }
                jobsToKeep.add(job);
            } else {
                String cmdWithoutAmpersand = job.command.replaceAll("\\s*&$", "");
                jobLines.add("[" + job.id + "]" + marker + "  Done                    " + cmdWithoutAmpersand);
            }
        }
        
        backgroundJobs = jobsToKeep;
        
        if (!jobLines.isEmpty()) {
            printOut(String.join("\n", jobLines), stdoutFile, appendStdout);
        }
    }
    
    private static void printOut(String text, String outputFile, boolean append) {
        if (outputFile != null) {
            try {
                File file = new File(outputFile);
                if (file.getParentFile() != null) {
                    file.getParentFile().mkdirs();
                }
                if (append) {
                    Files.write(file.toPath(), (text + "\n").getBytes(), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                } else {
                    Files.write(file.toPath(), (text + "\n").getBytes());
                }
            } catch (Exception e) {
                System.out.println(e.getMessage());
            }
        } else {
            System.out.println(text);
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