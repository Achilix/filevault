package com.filevault;

import java.awt.Desktop;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.charset.Charset;
import java.nio.file.FileSystems;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileStore;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.DateTimeException;
import java.time.format.DateTimeFormatter;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.logging.Level;
import java.util.logging.Logger;

public class AppState {
    private static final Logger LOGGER = Logger.getLogger(AppState.class.getName());
    private static final Pattern REGISTRY_VALUE = Pattern.compile(
            "^\\s*(DisplayName|DisplayIcon|InstallLocation|EstimatedSize|SystemComponent|UninstallString)\\s+REG_\\w+\\s+(.*)$",
            Pattern.CASE_INSENSITIVE);
    private static final long MIN_INDEXED_FILE_SIZE = 1024L * 1024L;
    private static final Set<String> EXCLUDED_SYSTEM_DIRECTORIES = Set.of(
            "windows", "program files", "program files (x86)", "programdata",
            "$recycle.bin", "system volume information", "recovery", "perflogs");
    private static final Set<String> EXCLUDED_SYSTEM_FILES = Set.of(
            "pagefile.sys", "swapfile.sys", "hiberfil.sys", "bootmgr", "bootmgr.efi",
            "dumpstack.log.tmp", "memory.dmp");

    public record IndexedFile(Path path, long size, LocalDateTime modified, String category) {}
    public record DuplicateGroup(String hash, long size, List<Path> paths) {}
    public record DriveUsage(Path root, long totalBytes, long usableBytes) {}
    public record InstalledApp(String name, Path installLocation, Path iconLocation,
                               String uninstallCommand, long sizeBytes) {}
    private record AppRegistryEntry(String name, Path installLocation, Path iconLocation,
                                    String uninstallCommand, long estimatedSizeBytes) {}

    private final Path preferencesDirectory = Path.of(System.getProperty("user.home"), ".filevault");
    private final Path preferencesFile = preferencesDirectory.resolve("settings.properties");
    private final Path indexCacheFile = preferencesDirectory.resolve("index-cache.tsv");
    private final List<Path> roots = new CopyOnWriteArrayList<>();
    private final List<IndexedFile> indexedFiles = new CopyOnWriteArrayList<>();
    private final List<DuplicateGroup> duplicates = new CopyOnWriteArrayList<>();
    private final List<InstalledApp> installedApps = new CopyOnWriteArrayList<>();
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();
    private final Properties settings = new Properties();
    private volatile boolean indexing;
    private volatile boolean indexingApps;

    private String backupLocation = Path.of(System.getProperty("user.home"), "FileVault-Backups").toString();
    private boolean startWithSystem;
    private boolean desktopNotifications = true;
    private boolean confirmBeforeDelete = true;
    private LocalDateTime lastBackup;

    public AppState() {
        loadSettings();
        if (System.getProperty("os.name", "").toLowerCase().startsWith("windows")) {
            for (Path root : FileSystems.getDefault().getRootDirectories()) {
                if (!root.toString().startsWith("\\\\") && Files.isDirectory(root)) {
                    Path normalized = root.toAbsolutePath().normalize();
                    if (!roots.contains(normalized)) {
                        roots.add(normalized);
                    }
                }
            }
        } else if (roots.isEmpty()) {
            Path documents = Path.of(System.getProperty("user.home"), "Documents");
            if (Files.isDirectory(documents)) {
                roots.add(documents);
            }
        }
        loadIndexCache();
    }

    public synchronized void addRoot(Path root) throws IOException {
        Path normalized = root.toAbsolutePath().normalize();
        if (!Files.isDirectory(normalized)) {
            throw new IOException("Not a directory: " + normalized);
        }
        if (!roots.contains(normalized)) {
            roots.add(normalized);
            saveRoots();
            saveSettings();
            refreshIndex();
        }
    }

    public synchronized void removeRoot(Path root) throws IOException {
        roots.remove(root);
        saveRoots();
        saveSettings();
        refreshIndex();
    }

    public synchronized void moveIndexedPathToTrash(Path path) throws IOException {
        Path normalized = path.toAbsolutePath().normalize();
        if (isProtectedFromDeletion(normalized)) {
            throw new IOException("Drive roots and protected system locations cannot be deleted here.");
        }
        boolean represented = Files.isDirectory(normalized)
                ? indexedFiles.stream().anyMatch(file -> file.path().startsWith(normalized))
                : indexedFiles.stream().anyMatch(file ->
                        file.path().toAbsolutePath().normalize().equals(normalized));
        if (!represented || (!Files.isDirectory(normalized) && !Files.isRegularFile(normalized))) {
            throw new IOException("This item is no longer available in the index.");
        }
        if (!Desktop.isDesktopSupported()) {
            throw new IOException("This system does not support moving files to the Recycle Bin.");
        }

        Desktop desktop;
        try {
            desktop = Desktop.getDesktop();
        } catch (UnsupportedOperationException | SecurityException ex) {
            throw new IOException("The system file manager is unavailable.", ex);
        }
        try {
            if (!desktop.isSupported(Desktop.Action.MOVE_TO_TRASH)) {
                throw new IOException("The system file manager does not support the Recycle Bin action.");
            }
            if (!desktop.moveToTrash(normalized.toFile())) {
                throw new IOException("The file could not be moved to the Recycle Bin.");
            }
        } catch (UnsupportedOperationException | SecurityException ex) {
            throw new IOException("The system file manager could not move the file to the Recycle Bin.", ex);
        }
        indexedFiles.removeIf(file -> file.path().toAbsolutePath().normalize().startsWith(normalized));
        List<DuplicateGroup> remainingDuplicates = duplicates.stream()
                .map(group -> new DuplicateGroup(group.hash(), group.size(),
                        group.paths().stream()
                                .filter(duplicatePath -> !duplicatePath.toAbsolutePath().normalize()
                                        .startsWith(normalized))
                                .toList()))
                .filter(group -> group.paths().size() > 1)
                .toList();
        duplicates.clear();
        duplicates.addAll(remainingDuplicates);
        saveIndexCache();
        notifyListeners();
    }

    public boolean isProtectedFromDeletion(Path path) {
        Path normalized = path.toAbsolutePath().normalize();
        Path volumeRoot = normalized.getRoot();
        return volumeRoot == null || normalized.equals(volumeRoot) || isProtectedSystemPath(normalized);
    }

    private boolean isProtectedSystemPath(Path path) {
        Path root = path.getRoot();
        if (root == null) {
            return false;
        }
        for (String directory : EXCLUDED_SYSTEM_DIRECTORIES) {
            if (path.startsWith(root.resolve(directory))) {
                return true;
            }
        }
        Path parent = path.getParent();
        Path name = path.getFileName();
        return parent != null && parent.equals(root) && name != null
                && EXCLUDED_SYSTEM_FILES.contains(name.toString().toLowerCase(Locale.ROOT));
    }

    public void refreshInstalledApps() throws IOException {
        if (!System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows")) {
            throw new IOException("Installed app discovery is currently supported on Windows only.");
        }

        indexingApps = true;
        notifyListeners();
        try {
            Map<String, AppRegistryEntry> registryApps = new LinkedHashMap<>();
            List<String> uninstallKeys = List.of(
                    "HKLM\\Software\\Microsoft\\Windows\\CurrentVersion\\Uninstall",
                    "HKLM\\Software\\WOW6432Node\\Microsoft\\Windows\\CurrentVersion\\Uninstall",
                    "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Uninstall",
                    "HKCU\\Software\\WOW6432Node\\Microsoft\\Windows\\CurrentVersion\\Uninstall");
            for (String key : uninstallKeys) {
                readInstalledApps(key, registryApps);
            }

            Map<Path, Long> measuredLocations = new HashMap<>();
            List<InstalledApp> results = new ArrayList<>();
            for (AppRegistryEntry app : registryApps.values()) {
                long size = app.estimatedSizeBytes();
                if (app.installLocation() != null
                        && !isPerUserAppData(app.installLocation())
                        && Files.isDirectory(app.installLocation())) {
                    Long measured = measuredLocations.get(app.installLocation());
                    if (measured == null) {
                        try {
                            measured = measureDirectory(app.installLocation());
                        } catch (IOException ignored) {
                            measured = 0L;
                        }
                        measuredLocations.put(app.installLocation(), measured);
                    }
                    if (measured > 0) {
                        size = measured;
                    }
                }
                results.add(new InstalledApp(app.name(), app.installLocation(), app.iconLocation(),
                        app.uninstallCommand(), size));
            }
            results.sort(Comparator.comparingLong(InstalledApp::sizeBytes).reversed()
                    .thenComparing(InstalledApp::name, String.CASE_INSENSITIVE_ORDER));
            installedApps.clear();
            installedApps.addAll(results);
        } finally {
            indexingApps = false;
            notifyListeners();
        }
    }

    private boolean isPerUserAppData(Path location) {
        for (String variable : List.of("APPDATA", "LOCALAPPDATA")) {
            String value = System.getenv(variable);
            if (value != null && !value.isBlank()) {
                Path appData = Path.of(value).toAbsolutePath().normalize();
                if (location.startsWith(appData)) {
                    return true;
                }
            }
        }
        return false;
    }

    private void readInstalledApps(String registryKey, Map<String, AppRegistryEntry> apps) throws IOException {
        Process process = new ProcessBuilder("reg.exe", "query", registryKey, "/s")
                .redirectErrorStream(true)
                .start();
        Map<String, String> values = new HashMap<>();
        StringBuilder output = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream(), Charset.defaultCharset()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                output.append(line).append(System.lineSeparator());
                if (line.startsWith("HKEY_")) {
                    addRegistryApp(values, apps);
                    values.clear();
                } else {
                    Matcher matcher = REGISTRY_VALUE.matcher(line);
                    if (matcher.matches()) {
                        values.put(matcher.group(1).toLowerCase(Locale.ROOT), matcher.group(2).trim());
                    }
                }
            }
        }

        int exitCode;
        try {
            exitCode = process.waitFor();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IOException("Installed app discovery was interrupted.", ex);
        }
        addRegistryApp(values, apps);
        if (exitCode > 1) {
            throw new IOException("Could not read installed apps from " + registryKey + ". " + output);
        }
    }

    private void addRegistryApp(Map<String, String> values, Map<String, AppRegistryEntry> apps) {
        String name = values.get("displayname");
        if (name == null || name.isBlank() || isSystemComponent(values.get("systemcomponent"))) {
            return;
        }
        Path location = parseInstallLocation(values.get("installlocation"));
        Path iconLocation = parseDisplayIcon(values.get("displayicon"));
        String uninstallCommand = values.get("uninstallstring");
        if (uninstallCommand != null && !uninstallCommand.isBlank()) {
            uninstallCommand = expandEnvironmentVariables(uninstallCommand.trim());
        } else {
            uninstallCommand = null;
        }
        long estimatedSize = parseEstimatedSize(values.get("estimatedsize"));
        String key = name.trim().toLowerCase(Locale.ROOT) + "|"
                + (location == null ? "" : location.toString().toLowerCase(Locale.ROOT));
        apps.putIfAbsent(key, new AppRegistryEntry(name.trim(), location, iconLocation,
                uninstallCommand, estimatedSize));
    }

    private boolean isSystemComponent(String value) {
        if (value == null) {
            return false;
        }
        try {
            return value.startsWith("0x")
                    ? Long.parseUnsignedLong(value.substring(2), 16) == 1
                    : Long.parseLong(value) == 1;
        } catch (NumberFormatException ex) {
            return false;
        }
    }

    private Path parseInstallLocation(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String expanded = expandEnvironmentVariables(value.trim().replace("\"", ""));
        try {
            Path location = Path.of(expanded).toAbsolutePath().normalize();
            return Files.isDirectory(location) ? location : null;
        } catch (InvalidPathException ex) {
            return null;
        }
    }

    private Path parseDisplayIcon(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String iconPath = value.trim();
        if (iconPath.startsWith("\"")) {
            int closingQuote = iconPath.indexOf('"', 1);
            if (closingQuote > 1) {
                iconPath = iconPath.substring(1, closingQuote);
            }
        } else {
            iconPath = iconPath.replaceFirst(",\\s*-?\\d+\\s*$", "");
        }
        try {
            Path path = Path.of(expandEnvironmentVariables(iconPath)).toAbsolutePath().normalize();
            return Files.isRegularFile(path) ? path : null;
        } catch (InvalidPathException ex) {
            return null;
        }
    }

    private String expandEnvironmentVariables(String value) {
        Matcher variables = Pattern.compile("%([^%]+)%").matcher(value);
        StringBuffer result = new StringBuffer();
        while (variables.find()) {
            String replacement = System.getenv(variables.group(1));
            variables.appendReplacement(result, Matcher.quoteReplacement(
                    replacement == null ? variables.group() : replacement));
        }
        variables.appendTail(result);
        return result.toString().trim();
    }

    private long parseEstimatedSize(String value) {
        if (value == null || value.isBlank()) {
            return 0;
        }
        try {
            long kilobytes = value.startsWith("0x")
                    ? Long.parseUnsignedLong(value.substring(2), 16)
                    : Long.parseLong(value);
            return Math.multiplyExact(kilobytes, 1024L);
        } catch (NumberFormatException | ArithmeticException ex) {
            return 0;
        }
    }

    private long measureDirectory(Path root) throws IOException {
        long[] size = {0};
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                if (attributes.isRegularFile()) {
                    size[0] += attributes.size();
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path file, IOException error) {
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path directory, IOException error) {
                return FileVisitResult.CONTINUE;
            }
        });
        return size[0];
    }

    public synchronized void refreshIndex() {
        indexing = true;
        duplicates.clear();
        notifyListeners();
        Map<Path, IndexedFile> cachedFiles = new HashMap<>();
        for (IndexedFile file : indexedFiles) {
            cachedFiles.put(file.path().toAbsolutePath().normalize(), file);
        }
        List<IndexedFile> refreshedFiles = new ArrayList<>();
        try {
            for (Path root : roots) {
                if (!Files.isDirectory(root)) {
                    continue;
                }
                try {
                    Files.walkFileTree(root, new SimpleFileVisitor<>() {
                        @Override
                        public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes) {
                            if (isExcludedSystemDirectory(root, directory)) {
                                return FileVisitResult.SKIP_SUBTREE;
                            }
                            return FileVisitResult.CONTINUE;
                        }

                        @Override
                        public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                            if (attributes.isRegularFile()
                                    && attributes.size() >= MIN_INDEXED_FILE_SIZE
                                    && !isExcludedSystemFile(root, file)) {
                                Path normalized = file.toAbsolutePath().normalize();
                                Instant modifiedInstant = attributes.lastModifiedTime().toInstant();
                                IndexedFile cached = cachedFiles.remove(normalized);
                                if (cached != null && cached.size() == attributes.size()
                                        && cached.modified().atZone(ZoneId.systemDefault())
                                                .toInstant().equals(modifiedInstant)) {
                                    refreshedFiles.add(cached);
                                } else {
                                    refreshedFiles.add(new IndexedFile(file, attributes.size(),
                                            LocalDateTime.ofInstant(modifiedInstant, ZoneId.systemDefault()),
                                            categoryFor(file)));
                                }
                            }
                            return FileVisitResult.CONTINUE;
                        }

                        @Override
                        public FileVisitResult visitFileFailed(Path file, IOException error) {
                            return FileVisitResult.CONTINUE;
                        }

                        @Override
                        public FileVisitResult postVisitDirectory(Path directory, IOException error) {
                            return FileVisitResult.CONTINUE;
                        }
                    });
                } catch (IOException ignored) {
                    // Skip a drive if it becomes unavailable during indexing.
                }
            }

            Collections.sort(refreshedFiles,
                    (left, right) -> right.modified().compareTo(left.modified()));
            indexedFiles.clear();
            indexedFiles.addAll(refreshedFiles);
            saveIndexCache(refreshedFiles);
        } finally {
            indexing = false;
            notifyListeners();
        }
    }

    private void loadIndexCache() {
        if (!Files.isRegularFile(indexCacheFile)) {
            return;
        }
        List<IndexedFile> cachedFiles = new ArrayList<>();
        try (var reader = Files.newBufferedReader(indexCacheFile, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                String[] fields = line.split("\t", -1);
                if (fields.length != 4) {
                    throw new IOException("Malformed index cache entry.");
                }
                Path path = Path.of(new String(Base64.getUrlDecoder().decode(fields[0]),
                        StandardCharsets.UTF_8)).toAbsolutePath().normalize();
                long size = Long.parseLong(fields[1]);
                Instant modifiedInstant = Instant.parse(fields[2]);
                String category = new String(Base64.getUrlDecoder().decode(fields[3]),
                        StandardCharsets.UTF_8);
                boolean underRoot = roots.stream().anyMatch(path::startsWith);
                if (size >= MIN_INDEXED_FILE_SIZE && underRoot) {
                    cachedFiles.add(new IndexedFile(path, size,
                            LocalDateTime.ofInstant(modifiedInstant, ZoneId.systemDefault()),
                            category));
                }
            }
        } catch (IOException | IllegalArgumentException | DateTimeException ex) {
            LOGGER.log(Level.WARNING, "Could not read the FileVault index cache; a fresh scan will replace it.",
                    ex);
            return;
        }
        indexedFiles.clear();
        indexedFiles.addAll(cachedFiles);
        Collections.sort(indexedFiles,
                (left, right) -> right.modified().compareTo(left.modified()));
    }

    private void saveIndexCache() {
        saveIndexCache(indexedFiles);
    }

    private void saveIndexCache(List<IndexedFile> files) {
        Path temporaryFile = indexCacheFile.resolveSibling(indexCacheFile.getFileName() + ".tmp");
        Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
        try {
            Files.createDirectories(indexCacheFile.getParent());
            try (BufferedWriter writer = Files.newBufferedWriter(temporaryFile, StandardCharsets.UTF_8)) {
                for (IndexedFile file : files) {
                    Instant modifiedInstant = file.modified().atZone(ZoneId.systemDefault()).toInstant();
                    writer.write(encoder.encodeToString(file.path().toString()
                            .getBytes(StandardCharsets.UTF_8)));
                    writer.write('\t');
                    writer.write(Long.toString(file.size()));
                    writer.write('\t');
                    writer.write(modifiedInstant.toString());
                    writer.write('\t');
                    writer.write(encoder.encodeToString(file.category()
                            .getBytes(StandardCharsets.UTF_8)));
                    writer.newLine();
                }
            }
            try {
                Files.move(temporaryFile, indexCacheFile, StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(temporaryFile, indexCacheFile, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ex) {
            LOGGER.log(Level.WARNING, "Could not save the FileVault index cache.", ex);
        }
    }

    private boolean isExcludedSystemDirectory(Path root, Path directory) {
        if (!root.equals(root.getRoot()) || directory.equals(root)) {
            return false;
        }
        Path parent = directory.getParent();
        if (parent == null || !parent.equals(root)) {
            return false;
        }
        Path name = directory.getFileName();
        return name != null && EXCLUDED_SYSTEM_DIRECTORIES.contains(
                name.toString().toLowerCase(java.util.Locale.ROOT));
    }

    private boolean isExcludedSystemFile(Path root, Path file) {
        if (!root.equals(root.getRoot()) || !root.equals(file.getParent())) {
            return false;
        }
        Path name = file.getFileName();
        return name != null && EXCLUDED_SYSTEM_FILES.contains(
                name.toString().toLowerCase(java.util.Locale.ROOT));
    }

    public synchronized void scanDuplicates() {
        Map<String, DuplicateCandidate> candidates = new LinkedHashMap<>();
        for (IndexedFile file : indexedFiles) {
            try {
                String hash = sha256(file.path());
                candidates.computeIfAbsent(hash + ":" + file.size(), key ->
                                new DuplicateCandidate(hash, file.size()))
                        .paths().add(file.path());
            } catch (IOException | NoSuchAlgorithmException ignored) {
                // Ignore unreadable files and continue the scan.
            }
        }
        duplicates.clear();
        for (DuplicateCandidate candidate : candidates.values()) {
            if (candidate.paths().size() > 1) {
                duplicates.add(new DuplicateGroup(candidate.hash(), candidate.size(),
                        List.copyOf(candidate.paths())));
            }
        }
        notifyListeners();
    }

    public synchronized String createBackup(List<Path> sources) throws IOException {
        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"));
        Path destination = Path.of(backupLocation).toAbsolutePath().normalize()
                .resolve("backup-" + stamp);
        Files.createDirectories(destination);
        for (Path source : sources) {
            if (!Files.exists(source)) {
                continue;
            }
            Path targetRoot = destination.resolve(source.getFileName());
            if (Files.isDirectory(source)) {
                try (Stream<Path> paths = Files.walk(source)) {
                    for (Path path : paths.toList()) {
                        Path relative = source.relativize(path);
                        Path target = targetRoot.resolve(relative.toString());
                        if (Files.isDirectory(path)) {
                            Files.createDirectories(target);
                        } else {
                            Files.createDirectories(target.getParent());
                            Files.copy(path, target, StandardCopyOption.REPLACE_EXISTING,
                                    StandardCopyOption.COPY_ATTRIBUTES);
                        }
                    }
                }
            } else {
                Files.createDirectories(targetRoot.getParent());
                Files.copy(source, targetRoot, StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.COPY_ATTRIBUTES);
            }
        }
        lastBackup = LocalDateTime.now();
        settings.setProperty("lastBackup", lastBackup.toString());
        saveSettings();
        notifyListeners();
        return destination.toString();
    }

    public void addListener(Runnable listener) {
        listeners.add(listener);
    }

    private void notifyListeners() {
        for (Runnable listener : listeners) {
            listener.run();
        }
    }

    public List<Path> getRoots() {
        return List.copyOf(roots);
    }

    public boolean isIndexing() {
        return indexing;
    }

    public List<IndexedFile> getIndexedFiles() {
        return List.copyOf(indexedFiles);
    }

    public List<DuplicateGroup> getDuplicates() {
        return List.copyOf(duplicates);
    }

    public long getTotalSize() {
        return indexedFiles.stream().mapToLong(IndexedFile::size).sum();
    }

    public Map<String, Long> getCategorySizes() {
        Map<String, Long> sizes = new LinkedHashMap<>();
        for (IndexedFile file : indexedFiles) {
            sizes.merge(file.category(), file.size(), Long::sum);
        }
        return sizes;
    }

    public List<DriveUsage> getDriveUsage() {
        Set<Path> driveRoots = new TreeSet<>(
                (left, right) -> String.CASE_INSENSITIVE_ORDER.compare(left.toString(), right.toString()));
        for (Path root : roots) {
            if (root.getRoot() != null) {
                driveRoots.add(root.getRoot());
            }
        }

        List<DriveUsage> usage = new ArrayList<>();
        for (Path root : driveRoots) {
            try {
                FileStore store = Files.getFileStore(root);
                usage.add(new DriveUsage(root, store.getTotalSpace(), store.getUsableSpace()));
            } catch (IOException ignored) {
                // Skip volumes that are unavailable while collecting capacity information.
            }
        }
        return List.copyOf(usage);
    }

    public List<InstalledApp> getInstalledApps() {
        return List.copyOf(installedApps);
    }

    public boolean isIndexingApps() {
        return indexingApps;
    }

    public String getBackupLocation() {
        return backupLocation;
    }

    public void setBackupLocation(String backupLocation) {
        this.backupLocation = backupLocation;
        settings.setProperty("backupLocation", backupLocation);
    }

    public boolean isStartWithSystem() {
        return startWithSystem;
    }

    public void setStartWithSystem(boolean startWithSystem) throws IOException {
        WindowsStartup.setEnabled(startWithSystem);
        this.startWithSystem = startWithSystem;
        settings.setProperty("startWithSystem", Boolean.toString(startWithSystem));
    }

    public boolean isDesktopNotifications() {
        return desktopNotifications;
    }

    public void setDesktopNotifications(boolean desktopNotifications) {
        this.desktopNotifications = desktopNotifications;
        settings.setProperty("desktopNotifications", Boolean.toString(desktopNotifications));
    }

    public boolean isConfirmBeforeDelete() {
        return confirmBeforeDelete;
    }

    public void setConfirmBeforeDelete(boolean confirmBeforeDelete) {
        this.confirmBeforeDelete = confirmBeforeDelete;
        settings.setProperty("confirmBeforeDelete", Boolean.toString(confirmBeforeDelete));
    }

    public LocalDateTime getLastBackup() {
        return lastBackup;
    }

    public synchronized void saveSettings() throws IOException {
        Files.createDirectories(preferencesDirectory);
        try (var output = Files.newOutputStream(preferencesFile)) {
            settings.store(output, "FileVault settings");
        }
    }

    private void saveRoots() throws IOException {
        settings.setProperty("roots", String.join("|",
                roots.stream().map(Path::toString).toList()));
    }

    private void loadSettings() {
        if (!Files.isRegularFile(preferencesFile)) {
            return;
        }
        try (var input = Files.newInputStream(preferencesFile)) {
            settings.load(input);
            backupLocation = settings.getProperty("backupLocation", backupLocation);
            startWithSystem = Boolean.parseBoolean(settings.getProperty("startWithSystem", "false"));
            desktopNotifications = Boolean.parseBoolean(settings.getProperty("desktopNotifications", "true"));
            confirmBeforeDelete = Boolean.parseBoolean(settings.getProperty("confirmBeforeDelete", "true"));
            String last = settings.getProperty("lastBackup");
            if (last != null) {
                lastBackup = LocalDateTime.parse(last);
            }
            for (String root : settings.getProperty("roots", "").split("\\|")) {
                if (!root.isBlank()) {
                    roots.add(Path.of(root));
                }
            }
        } catch (IOException ignored) {
            // Use defaults if settings cannot be read.
        }
    }

    private String sha256(Path path) throws IOException, NoSuchAlgorithmException {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (var input = Files.newInputStream(path)) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = input.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }
        }
        StringBuilder hash = new StringBuilder();
        for (byte value : digest.digest()) {
            hash.append(String.format("%02x", value));
        }
        return hash.toString();
    }

    public static String categoryFor(Path path) {
        String name = path.getFileName().toString().toLowerCase();
        int dot = name.lastIndexOf('.');
        String extension = dot >= 0 ? name.substring(dot + 1) : "";
        if (extension.matches("jpg|jpeg|png|gif|bmp|svg|tiff|webp")) {
            return "Pictures";
        }
        if (extension.matches("mp4|mkv|avi|mov|wmv|flv|webm")) {
            return "Videos";
        }
        if (extension.matches("mp3|wav|flac|aac|ogg|m4a")) {
            return "Audio";
        }
        if (extension.matches("pdf|doc|docx|txt|rtf|odt|xls|xlsx|ppt|pptx|csv")) {
            return "Documents";
        }
        if (extension.matches("zip|rar|7z|tar|gz|bz2")) {
            return "Archives";
        }
        if (extension.matches("java|js|ts|tsx|jsx|py|c|cpp|h|html|css|json|xml|yaml|yml|sql")) {
            return "Code";
        }
        return "Other";
    }

    private static class DuplicateCandidate {
        private final String hash;
        private final long size;
        private final List<Path> paths = new ArrayList<>();

        DuplicateCandidate(String hash, long size) {
            this.hash = hash;
            this.size = size;
        }

        String hash() {
            return hash;
        }

        long size() {
            return size;
        }

        List<Path> paths() {
            return paths;
        }
    }
}
