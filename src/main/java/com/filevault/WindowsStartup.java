package com.filevault;

import com.formdev.flatlaf.FlatDarkLaf;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

final class WindowsStartup {
    private static final String RUN_KEY = "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Run";
    private static final String VALUE_NAME = "FileVault";

    private WindowsStartup() {}

    static void setEnabled(boolean enabled) throws IOException {
        if (!System.getProperty("os.name", "").toLowerCase().startsWith("windows")) {
            if (enabled) {
                throw new IOException("Automatic sign-in startup is supported on Windows only.");
            }
            return;
        }
        if (enabled) {
            String command = startupCommand();
            runRegistryCommand("add", RUN_KEY, "/v", VALUE_NAME, "/t", "REG_SZ",
                    "/d", command, "/f");
        } else {
            ProcessResult query = runRegistryCommandAllowFailure("query", RUN_KEY, "/v", VALUE_NAME);
            if (query.exitCode() != 0) {
                String output = query.output().toLowerCase(Locale.ROOT);
                if (output.contains("unable to find") || output.contains("cannot find")
                        || output.contains("not found")) {
                    return;
                }
                throw new IOException("Could not check the Windows startup registration: "
                        + query.output());
            }
            runRegistryCommand("delete", RUN_KEY, "/v", VALUE_NAME, "/f");
        }
    }

    private static String startupCommand() throws IOException {
        Path javaHome = Path.of(System.getProperty("java.home"));
        Path javaw = javaHome.resolve("bin").resolve("javaw.exe");
        if (!Files.isRegularFile(javaw)) {
            throw new IOException("Could not locate javaw.exe under " + javaHome);
        }

        Set<String> classpathEntries = new LinkedHashSet<>();
        classpathEntries.add(codeLocation(Main.class));
        classpathEntries.add(codeLocation(FlatDarkLaf.class));
        String classpath = String.join(java.io.File.pathSeparator, classpathEntries);
        return quoteArgument(javaw.toString()) + " -cp " + quoteArgument(classpath)
                + " com.filevault.Main --background";
    }

    private static String codeLocation(Class<?> type) throws IOException {
        try {
            return Path.of(type.getProtectionDomain().getCodeSource().getLocation().toURI())
                    .toAbsolutePath().normalize().toString();
        } catch (URISyntaxException | NullPointerException ex) {
            throw new IOException("Could not resolve the startup location for "
                    + type.getName(), ex);
        }
    }

    private static String quoteArgument(String argument) {
        StringBuilder quoted = new StringBuilder("\"");
        int backslashes = 0;
        for (int i = 0; i < argument.length(); i++) {
            char current = argument.charAt(i);
            if (current == '\\') {
                backslashes++;
            } else if (current == '"') {
                quoted.append("\\".repeat(backslashes * 2 + 1)).append('"');
                backslashes = 0;
            } else {
                quoted.append("\\".repeat(backslashes)).append(current);
                backslashes = 0;
            }
        }
        quoted.append("\\".repeat(backslashes * 2)).append('"');
        return quoted.toString();
    }

    private static void runRegistryCommand(String... arguments) throws IOException {
        ProcessResult result = runRegistryCommandAllowFailure(arguments);
        if (result.exitCode() != 0) {
            throw new IOException("Windows startup registration failed: " + result.output());
        }
    }

    private static ProcessResult runRegistryCommandAllowFailure(String... arguments) throws IOException {
        String[] command = new String[arguments.length + 1];
        command[0] = "reg.exe";
        System.arraycopy(arguments, 0, command, 1, arguments.length);
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes(), Charset.defaultCharset()).trim();
        try {
            return new ProcessResult(process.waitFor(), output);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IOException("Windows startup registration was interrupted.", ex);
        }
    }

    private record ProcessResult(int exitCode, String output) {}
}
