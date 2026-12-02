# FileVault

FileVault is a Java desktop storage explorer for browsing large local files, understanding drive capacity, inspecting installed Windows applications, finding duplicate content, and making copies of selected files and folders.

The application is built with Java Swing and FlatLaf. It currently targets Windows as its primary platform. File indexing and basic file operations use Java's standard filesystem APIs; installed-app discovery, startup registration, and the system tray integrate with Windows.

> **Project status:** FileVault is an active work in progress. This README describes the implementation that exists today. Proposed improvements are listed separately from working features.

## Contents

- [Highlights](#highlights)
- [Technology stack](#technology-stack)
- [Architecture](#architecture)
- [Requirements](#requirements)
- [Run from source](#run-from-source)
- [Use the portable Windows app](#use-the-portable-windows-app)
- [Features and workflows](#features-and-workflows)
- [Indexing rules](#indexing-rules)
- [I/O and operating-system integrations](#io-and-operating-system-integrations)
- [Threading and UI responsiveness](#threading-and-ui-responsiveness)
- [Local data and privacy](#local-data-and-privacy)
- [Limitations](#limitations)
- [Development and validation](#development-and-validation)
- [Project structure](#project-structure)
- [Recommended next additions](#recommended-next-additions)
- [Troubleshooting](#troubleshooting)
- [License](#license)

## Highlights

- Dashboard with indexed-file totals, drive capacity, largest indexed folders, duplicate-group count, and backup status.
- Searchable drive/folder/file tree with open, copy-path, properties, and Recycle Bin actions.
- Installed Windows app discovery with measured or registry-estimated installation size.
- Category summaries and per-category file lists.
- SHA-256 duplicate-content scanning.
- User-selected file and folder backups.
- Persistent local metadata cache for showing previous index results immediately.
- Optional Windows sign-in startup, hidden window, and tray menu.
- Portable Windows app bundle with a native `.exe` launcher and bundled Java runtime.

## Technology stack

| Area | Technology | Use in FileVault |
|---|---|---|
| Language | Java | Application logic and desktop UI. |
| Java compatibility | Java 17 source and target | Maven compiles application bytecode for Java 17 or newer. |
| Desktop UI | Java Swing | Main window, navigation, pages, tree, tables, dialogs, and controls. |
| Look and feel | FlatLaf 3.5.4 | Dark Swing theme and modern component styling. |
| Build and dependencies | Apache Maven | Compilation, dependency resolution, tests, JAR creation, and packaging inputs. |
| Filesystem access | `java.nio.file` (`Files`, `Path`, `FileStore`, `Files.walkFileTree`) | Drive discovery, directory traversal, file metadata, settings/cache I/O, backups, and file operations. |
| File metadata | `BasicFileAttributes` | File size, last-modified time, and regular-file checks during indexing. |
| Duplicate detection | `java.security.MessageDigest` (SHA-256) | Hashes file contents to identify identical indexed files. |
| Desktop integration | `java.awt.Desktop` and `SystemTray` | Open files/folders, move selected items to the system trash, and display a tray icon/menu. |
| Windows integration | `reg.exe` via `ProcessBuilder` | Read uninstall registry records and optionally register sign-in startup for the current user. |
| Packaging | JDK `jpackage` | Creates the Windows app image, native `.exe` launcher, and bundled Java runtime. |

The project does not use a database, web server, cloud service, or remote file-indexing service. Its only declared Maven application dependency is FlatLaf.

## Architecture

### High-level component view

```text
Main
├── AppStyle / FlatLaf setup
├── AppState (one shared instance)
│   ├── configured scan roots
│   ├── in-memory indexed files and duplicate groups
│   ├── installed-app results
│   ├── local settings and index cache
│   └── backup and filesystem operations
└── MainFrame
    ├── HeaderPanel
    ├── SidebarPanel
    └── CardLayout page container
        ├── DashboardPanel
        ├── FilesPanel
        ├── AppsPanel
        ├── CategoriesPanel
        ├── DuplicatesPanel
        ├── BackupPanel
        └── SettingsPanel
```

`Main` configures FlatLaf and the shared typography, creates one `AppState`, and opens `MainFrame`. `MainFrame` passes that same state object to each page so that indexing, settings, and actions are consistent across the UI. `AppState` is the application's shared state and service layer; page panels render that state and invoke its operations.

### Index and cache data flow

```text
Application starts
   │
   ├── Load settings and configured roots
   ├── Discover default drive roots (Windows) or Documents (other platforms)
   ├── Load cached file metadata into memory
   └── Display cached results
          │
          └── Background filesystem scan
                ├── Walk each configured root
                ├── Skip configured root-level system locations
                ├── Keep regular files >= 1 MiB
                ├── Reuse cached record if size and modified time match
                └── Atomically replace the local cache with the refreshed index
```

The cache is an optimization for startup display; it is not a filesystem change journal. To verify the current filesystem state, FileVault still traverses configured roots and reads file metadata during a refresh.

### UI organization

- `MainFrame` owns the navigation and page-card container.
- `SidebarPanel` emits page-selection actions; `MainFrame` changes the active `CardLayout` card and page title.
- Each `*Panel` implements one area of the UI.
- `AppState` exposes immutable snapshots of indexed files, categories, duplicates, roots, and app results to its consumers.
- State changes notify registered listeners; Swing components schedule their UI refreshes on the Swing event dispatch thread.

### Index record

An indexed file record contains:

- Absolute file path
- File size in bytes
- Last-modified timestamp
- Category derived from the filename extension

The cache serializes the path and category as URL-safe Base64 fields and stores the size and modification instant as text in a tab-separated file. The cache file is written to a temporary sibling and moved into place, using an atomic move when the filesystem supports it.

## Requirements

### To build or run from source

- JDK 17 or newer
- Apache Maven 3.8 or newer
- Windows is the primary target. Installed-app discovery and Windows sign-in registration only work on Windows.

Check the installed tools from PowerShell:

```powershell
java -version
mvn -version
```

### To create the portable Windows app

- Windows
- Maven
- A JDK installation that provides `jpackage`

The packaging script resolves `jpackage` from the current `PATH`, builds an application image, and uses the JDK's bundled runtime tooling. The JDK used for packaging determines the Java runtime included in the resulting app image.

## Run from source

From PowerShell in the repository root:

```powershell
mvn clean compile
mvn compile org.codehaus.mojo:exec-maven-plugin:3.5.0:java "-Dexec.mainClass=com.filevault.Main"
```

Keep the quotes around `-Dexec.mainClass` in PowerShell. Maven resolves FlatLaf and other runtime dependencies for this command. Running `java -cp target\classes com.filevault.Main` alone omits FlatLaf and will fail to start.

## Use the portable Windows app

A portable app image can be created with:

```powershell
.\scripts\package-windows.ps1
```

The package output is:

```text
target\
  dist\
    FileVault\
      FileVault.exe
      app\
      runtime\
    FileVault-portable-windows.zip
```

Run `target\dist\FileVault\FileVault.exe` while leaving the `app` and `runtime` folders alongside it. To share the app, distribute `FileVault-portable-windows.zip`; the recipient should extract the complete ZIP and run `FileVault\FileVault.exe` from the extracted folder.

This is a **portable application bundle**, not an installer and not a self-contained single-file executable. The `.exe` launcher requires the adjacent app files and bundled runtime. A Windows installer package with installation shortcuts and post-install launch is a separate packaging task; the Windows `jpackage` installer backend requires WiX Toolset.

## Features and workflows

### Dashboard

The Dashboard reports:

- Number of indexed files meeting the minimum size threshold.
- Sum of indexed file sizes. This is not the same as total drive usage.
- Number of duplicate groups found by a duplicate scan.
- Last backup status/time.
- Drive total and usable space from the operating system.
- Largest parent folders calculated from indexed files.

**+ Add folder** adds a folder as an index root and starts a refresh. Drive capacity is sourced from `FileStore`; indexed size is calculated from eligible file records.

### Files

The Files page renders indexed file records in a tree organized as drive → containing directories → files. The search box filters by path. Double-clicking an item opens it with the platform's default handler.

Right-click a file or directory for applicable actions:

- Open the item in its default application or the system file manager.
- Open its containing directory.
- Copy the full path.
- View indexed properties.
- Move an eligible item to the system Recycle Bin.

Directories are represented in this view when they contain at least one indexed file. A directory move sends the whole directory and all its contents to the Recycle Bin, including files below the indexing threshold. Drive roots and protected system locations are blocked from deletion.

### Apps

On Windows, the Apps page reads uninstall records from the 64-bit and 32-bit Windows registry locations for both machine-wide and current-user apps.

Where possible, FileVault measures the reported install directory. If no useful measurement is available, it uses the registry's `EstimatedSize` value when present. Right-click actions can open the reported application executable or shortcut, open its install folder, copy the install path, view properties, and launch the registered uninstaller after confirmation.

App size is approximate: install directories can contain shared files, the registry can be incomplete, and per-user AppData and caches are excluded. Uninstall commands are launched as a process argument list, not by passing the entire command through `cmd.exe`.

### Categories

Categories are derived from filename extensions: Pictures, Videos, Audio, Documents, Archives, Code, and Other. Double-click a category to list indexed files with their extension/type, size, and location. The list supports open, open-containing-folder, copy path, properties, and Recycle Bin actions.

### Duplicates

Choose **Scan duplicates** to calculate SHA-256 content hashes for the indexed files. A file's size is combined with its hash when grouping results. The view reports groups with multiple matching paths; it does not automatically delete files. Unreadable files are skipped by the current duplicate scan.

### Backups

Choose **Choose folders and create backup**, select files/folders, and FileVault copies them under the configured backup directory using a timestamped folder name. Directory structure under each selected folder is retained. Files are copied with their filesystem attributes where supported; backups are not compressed.

FileVault records the time of the last backup but does not yet include a restore, verification, schedule, or incremental-backup workflow. A backup is a copy, not a synchronization operation.

### Settings

Settings currently expose:

- Default backup destination.
- Confirmation before deleting files.
- Start FileVault at Windows sign-in and keep it available in the system tray.
- Desktop notifications preference.

Saving the sign-in option adds or removes a `FileVault` value in the current user's Windows Run registry key. It is opt-in and takes effect the next time that user signs in. At sign-in FileVault starts with the window hidden; use the tray icon's **Open FileVault** or **Exit** actions. Closing the window hides it rather than exiting. If a system tray is unavailable, the window stays visible.

The project has no installer yet, so it cannot start immediately after an installation completes. Startup registration uses the Java executable and application/dependency locations from the current launch; those locations must remain available for automatic startup to work.

## Indexing rules

- On Windows, FileVault discovers available filesystem roots and excludes UNC-style roots from automatic root discovery. Additional folders can be added manually.
- On other platforms, it uses the user's Documents directory when available.
- Only regular files at least **1 MiB (1,048,576 bytes)** are included in indexed totals, category results, and duplicate scans.
- The scanner traverses directories and reads file metadata even for files below the threshold; the threshold does not make the traversal itself free.
- When a drive root is scanned, configured system directories and system files at that root are skipped. The excluded directory names include Windows/application folders, ProgramData, Recovery, Recycle Bin, and volume metadata locations.
- Inaccessible files/directories and roots that become unavailable during traversal are skipped.
- Symbolic links are not followed by the default `Files.walkFileTree` behavior.
- The cache lets the UI show prior results immediately. A background refresh still walks configured roots; it reuses a cached record if its size and last-modified time are unchanged and drops records that are no longer found.
- Installed applications are discovered separately from file indexing. App folder measurement is not part of the indexed-file totals.

## I/O and operating-system integrations

| Operation | API/mechanism | Details |
|---|---|---|
| Enumerate files | `Files.walkFileTree` and `SimpleFileVisitor` | Walks configured roots, reads `BasicFileAttributes`, filters files, and skips inaccessible entries. |
| Read drive capacity | `Files.getFileStore` / `FileStore` | Reads total and usable volume bytes for dashboard drive bars. |
| Read/write settings | `java.util.Properties`, `Files.newInputStream`, `Files.newOutputStream` | Stores local preferences, scan roots, backup path, and last-backup timestamp. |
| Read/write index cache | UTF-8 buffered readers/writers and `Files.move` | Stores metadata locally and replaces the cache file atomically where supported. |
| Open files/folders | `Desktop.open` | Delegates to the operating system's default application/file manager. |
| Recycle Bin operation | `Desktop.moveToTrash` | Used only when the platform reports support for the action. |
| Create backup | `Files.walk`, `Files.createDirectories`, `Files.copy` | Copies selected sources and preserves file attributes where supported. |
| Detect duplicate content | `MessageDigest` with SHA-256 | Reads each indexed file as a byte stream and hashes its content. |
| Discover apps | `reg.exe query` via `ProcessBuilder` | Reads registry uninstall records and parses names, icon paths, install locations, estimated size, and uninstall commands. |
| Launch uninstaller | `ProcessBuilder` | Parses the registered Windows command line into arguments and launches the process without a command shell. |
| Register sign-in startup | `reg.exe add/delete` via `ProcessBuilder` | Adds/removes a current-user Run-key value when the user enables/disables startup in Settings. |
| Tray controls | `SystemTray`, `TrayIcon`, `PopupMenu` | Provides Open and Exit actions for background runs. |

All indexing and preferences are local. FileVault currently does not upload data to a service, write file contents to a remote database, or provide remote access.

## Threading and UI responsiveness

Swing components are expected to be created and updated on the Swing event dispatch thread (EDT). Long-running operations use `SwingWorker` so the UI can remain responsive:

- File indexing/refresh.
- Installed-app registry discovery and folder-size measurement.
- Duplicate hashing.
- Backup creation.

`SwingWorker.doInBackground()` performs the operation; its `done()` callback reports completion or errors to the UI. `AppState` notifies registered listeners when shared data changes, and panels schedule visual updates on the EDT. Loading settings and the cache happens while initializing shared state before the main window is displayed.

The current full index refresh is a metadata walk, not an incremental filesystem journal. There is no pause/cancel control or per-drive progress indicator yet.

## Local data and privacy

| Data | Default location | Contents |
|---|---|---|
| Settings and scan roots | `<user home>\.filevault\settings.properties` | Preferences, added roots, backup destination, startup preference, confirmation preference, and last-backup time. |
| Cached file index | `<user home>\.filevault\index-cache.tsv` | File paths, sizes, modification instants, and categories. Does not contain the indexed file contents. |
| Backups | `<user home>\FileVault-Backups\` | Timestamped copies of user-selected files/folders; destination can be changed in Settings. |
| Application contents | Original file locations | FileVault reads metadata and reads file bytes for duplicate hashing; it does not relocate files unless the user requests a Recycle Bin action or backup copy. |

The index is rebuilt/reconciled against the filesystem on launch. Removing the cache file causes FileVault to perform a fresh scan; it does not delete source files or backups. The app reads local Windows uninstall registry records to populate Apps.

## Limitations

- The first scan must traverse the selected drives and can take time. A cache improves initial display but does not eliminate the later metadata walk.
- The index is held in memory; very large file populations can require significant memory.
- There is no pause/cancel scan control, background scheduler, or per-drive scan progress yet.
- App storage values are estimates and omit per-user AppData/cache data.
- Installed-app discovery and sign-in startup integration are Windows-specific.
- Desktop notifications are currently a saved setting only; notification delivery is not implemented.
- Backups have no restore/verification/scheduling UI yet.
- The portable `.exe` requires its accompanying app/runtime files; it is not a single-file standalone executable.
- There is no Windows installer yet. The `jpackage` installer backend requires WiX Toolset.
- The Maven test lifecycle currently has no Java test source files under `src/test`.

## Development and validation

### Compile

```powershell
mvn clean compile
```

### Run the Maven test lifecycle

```powershell
mvn test
```

There are currently no test cases, so Maven reports that there are no tests to run.

### Run the application from the source tree

```powershell
mvn compile org.codehaus.mojo:exec-maven-plugin:3.5.0:java "-Dexec.mainClass=com.filevault.Main"
```

### Build the portable Windows app

```powershell
.\scripts\package-windows.ps1
```

The script performs a clean Maven package, copies runtime dependencies beside the application JAR, invokes `jpackage --type app-image`, stages the generated app outside the repository before copying it into `target\dist`, and creates the portable ZIP. The staging step avoids resource-editing/file-lock problems when the repository is in a synchronized folder.

## Project structure

```text
filevault/
├── pom.xml
├── README.md
├── scripts/
│   └── package-windows.ps1       Portable Windows app build
└── src/
    └── main/
        ├── java/com/filevault/
        │   ├── Main.java         App entry point and look-and-feel setup
        │   ├── MainFrame.java    Main window, shared state, and page navigation
        │   ├── AppState.java     Index, cache, settings, backups, and app discovery
        │   ├── AppTray.java      System tray menu and window lifecycle
        │   ├── WindowsStartup.java Windows current-user sign-in registration
        │   ├── DashboardPanel.java Dashboard metrics and drive capacity
        │   ├── FilesPanel.java   Drive/folder/file tree and file actions
        │   ├── AppsPanel.java    Installed Windows apps
        │   ├── CategoriesPanel.java Category summary and file browser
        │   ├── DuplicatesPanel.java Duplicate scan and result list
        │   ├── BackupPanel.java  User-selected backup creation
        │   ├── SettingsPanel.java Preferences UI
        │   ├── SidebarPanel.java Page navigation
        │   ├── HeaderPanel.java  Page title and scan status
        │   ├── AppStyle.java     Shared typography
        │   ├── AppIcon.java      Vector navigation/fallback icons
        │   └── AppLogo.java      Packaged logo loader
        └── resources/com/filevault/
            ├── filevault-logo.png App/window/sidebar logo
            └── filevault.ico      Windows executable icon
```

## Recommended next additions

These are recommendations, not features currently available:

1. **Backup restore and verification:** Preview backup contents, verify copied files, handle collisions, and restore safely.
2. **Scan controls:** Per-drive progress, cancel/pause, user-configurable exclusions and size threshold, and clearer scan error reporting.
3. **Automated tests:** Cover cache serialization, category mapping, index filtering, protected deletion, duplicate hashing, startup command construction, and backup behavior.
4. **Installable Windows release:** Add a signed installer, shortcuts, upgrade/uninstall handling, and an explicit post-install launch option.
5. **Working desktop notifications:** Implement notifications or remove the inactive setting.
6. **Application storage breakdown:** Explain which paths contribute to app size and label measured values versus registry estimates.
7. **More file filters:** Add size ranges, modification dates, extension/category filters, and drive selection.
8. **Cache scalability:** Consider a versioned cache format or embedded database if index size becomes too large for the current text cache.

## Troubleshooting

### `NoClassDefFoundError` for `com.formdev.flatlaf.FlatDarkLaf`

Running only `java -cp target\classes com.filevault.Main` leaves out Maven dependencies. Use the Maven run command above or launch the generated portable app bundle.

### No files appear

Wait for indexing to complete. Confirm the files are at least 1 MiB, are under an indexed root, and are not in an excluded root-level system directory. Inaccessible paths are skipped. Use **+ Add folder** to include another directory.

### Cached results appear out of date

Cached results are displayed before the background refresh finishes. Wait for the refresh status to clear. The cache uses size and last-modified metadata; if the scan cannot access a root, its current filesystem contents may not be reflected until that root is accessible.

### The first scan is slow

FileVault must enumerate the configured directory trees. The size threshold only filters which files enter the index; it does not prevent traversing those directories.

### Apps or app sizes are missing

App discovery is Windows-only and relies on uninstall registry records. An app without an install location or `EstimatedSize` may not have a usable size. AppData and caches are excluded.

### The portable app does not start on another computer

Extract the entire ZIP and keep the `FileVault.exe`, `app`, and `runtime` paths together. The `.exe` is a launcher, not a standalone file.

## License

This project does not currently declare a license. Add a `LICENSE` file before distributing or accepting contributions under specific reuse terms.
