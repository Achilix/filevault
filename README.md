# FileVault

FileVault is a Java desktop application for exploring local files, understanding where storage is being used, and managing selected files and installed applications. The interface is built with Swing and FlatLaf.

> **Project status:** FileVault is an active work in progress. The features and limitations below describe the current implementation; suggested future work is listed separately.

## Contents

- [Features](#features)
- [Requirements](#requirements)
- [Quick start](#quick-start)
- [Using FileVault](#using-filevault)
- [Indexing and privacy](#indexing-and-privacy)
- [Settings and saved data](#settings-and-saved-data)
- [Limitations](#limitations)
- [Recommended next additions](#recommended-next-additions)
- [Development](#development)
- [Project structure](#project-structure)
- [Troubleshooting](#troubleshooting)
- [License](#license)

## Features

- **Dashboard:** Shows the number and total size of indexed files, duplicate-group count, backup status, drive capacity, and largest folders containing indexed files.
- **Branding:** Uses the supplied FileVault artwork in the application window/taskbar and the sidebar.
- **Files:** Displays indexed files in a drive-and-folder tree. Search by file or folder path, open items, reveal containing folders, copy paths, view properties, and move eligible files or folders to the Recycle Bin.
- **Apps:** Reads installed-app entries from the Windows uninstall registry and estimates their storage use from the install folder or the registry's reported size.
- **Categories:** Groups indexed files into Pictures, Videos, Audio, Documents, Archives, Code, and Other. Double-click a category to browse its files and their type, size, and location.
- **Duplicates:** Compares indexed files by SHA-256 hash and file size to identify matching content. Scanning is started manually from the Duplicates page.
- **Backups:** Copies selected files and folders to a timestamped backup directory.
- **Settings:** Saves the default backup location, confirmation-before-delete preference, and other preferences.

## Requirements

- JDK 17 or newer
- Apache Maven 3.8 or newer
- Windows is the primary target. Installed-app discovery uses the Windows registry and is only supported on Windows.

Check that Java and Maven are available:

```powershell
java -version
mvn -version
```

## Quick start

Open PowerShell in the repository directory, then run:

```powershell
mvn clean compile
mvn compile org.codehaus.mojo:exec-maven-plugin:3.5.0:java "-Dexec.mainClass=com.filevault.Main"
```

Keep the quotes around the `-Dexec.mainClass` argument when running from PowerShell.

The Maven run command supplies the runtime dependencies, including FlatLaf. Running `java -cp target\classes com.filevault.Main` by itself does not include those dependencies.

## Using FileVault

### Dashboard

The Dashboard summarizes the current index and shows system drive capacity separately from indexed file size:

- **Indexed file size** is the sum of indexed files at least 1 MiB; it is not the amount of disk space used by the drive.
- **Drive space** comes from the operating system's volume capacity information.
- **Largest folders** are based on indexed files and are not a complete measurement of every file in each folder.

Use **+ Add folder** to add another folder to the indexing roots.

### Files

The Files page shows indexed files within their containing drive and directory. Use the search field to filter file and folder paths. Double-click a file or folder to open it using the operating system's default application or file manager.

Right-click a file or folder for actions such as:

- Open the item or its containing folder
- Copy its full path
- View properties
- Move an eligible file or folder to the Recycle Bin

Folder deletion moves the folder and all of its contents, including small files that FileVault does not index. Confirmation is enabled by default and can be changed in Settings. Drive roots and protected system locations cannot be deleted from FileVault.

### Apps

The Apps page reads installed-app entries from Windows registry uninstall records. It measures the reported install directory when possible and falls back to the registry's estimated size when available. That estimate may be incomplete or inaccurate.

Right-click an app to open its install folder, copy the install path, view properties, or open a reported executable/shortcut when available. **Uninstall** starts the app's registered uninstaller after confirmation; FileVault does not delete the install directory as a substitute for uninstalling.

Per-user AppData and cache folders are not included in the app storage measurement.

### Categories

Categories are assigned by file extension. Double-click a category to open a list of its indexed files, including file type, size, and location. The file list supports opening a file or its containing folder, copying its path, viewing properties, and moving the file to the Recycle Bin.

### Duplicates

Choose **Scan duplicates** to compare indexed files by SHA-256 content hash and size. FileVault reports groups of matching files and their locations. The Duplicates page identifies copies; it does not automatically delete them.

### Backups

Choose **Choose folders and create backup**, select one or more files or folders, and FileVault copies them into a timestamped directory under the configured backup location. The default destination is:

```text
<user home>\FileVault-Backups\backup-<date-and-time>\
```

Backups are ordinary copied files and folders, not compressed archives. FileVault currently records the last backup time but does not provide a restore workflow.

### Settings

Settings currently include:

- Default backup destination
- Confirmation before deleting files
- Start FileVault with Windows
- Desktop notifications

The selected values are saved, but Windows auto-start registration and desktop notification delivery are not implemented yet.

## Indexing and privacy

- On Windows, FileVault starts with available local drive roots. Network/UNC roots are not automatically added.
- On other platforms, it uses the Documents directory as its default root when that directory exists.
- When indexing Windows drive roots, it skips common system directories and selected system files, including Windows and application system folders, paging/hibernation files, and Recycle Bin locations.
- Only regular files at least **1 MiB (1,048,576 bytes)** are added to the index. Smaller files are not included in category totals, indexed-size figures, or duplicate scans.
- The scanner still traverses directory entries to determine which files qualify, so indexing a large drive can take time and use disk resources.
- Inaccessible paths are skipped. The index is held in memory and rebuilt on startup; it is not a persistent search database.
- Installed-app discovery reads local Windows registry data. FileVault does not currently include a remote database, cloud sync, or remote-access service.
- Preferences are stored locally in `<user home>\.filevault\settings.properties`.

## Settings and saved data

| Data | Default location | Notes |
|---|---|---|
| Preferences and indexing roots | `<user home>\.filevault\settings.properties` | Stores local preferences and folders/drives added for indexing. |
| Backups | `<user home>\FileVault-Backups\` | Can be changed in Settings. Each backup is a timestamped directory. |
| File index | Memory only | Rebuilt when the application starts; indexed file contents are not copied into a separate database. |

Deleting files uses the system's Recycle Bin action where the platform supports it. A folder move includes all of its contents, not only the files visible in FileVault's index.

## Limitations

- A first scan can be slow because FileVault walks selected drive/folder trees. There is no persistent index cache or pause/cancel control yet.
- The 1 MiB threshold reduces indexed results but does not avoid traversing small files and directories.
- App sizes are estimates. They do not include per-user AppData or caches, and the registry may not provide a usable install location or size.
- Installed-app discovery is Windows-only.
- Backup creation copies data but there is no restore, verification, scheduling, or incremental-backup workflow yet.
- The Start with Windows and desktop notifications settings are saved preferences only; their operating-system integrations are not implemented yet.
- A Maven build/run workflow is provided, but a packaged installer or self-contained release is not included.

## Recommended next additions

The following are recommendations, not features currently available:

1. **Backup restore and verification:** Add a restore flow, verify copied files, handle name collisions, and display backup contents before restoring.
2. **Better scan controls:** Show per-drive progress, allow pause/cancel, let users choose excluded folders and minimum file size, and support resuming scans.
3. **Useful file filters:** Add filters for extension/category, size range, modified date, and drive; provide sorting and clearer empty/loading states.
4. **Safe cleanup workflow:** Show a review screen with exact paths and sizes before bulk deletion; preserve Recycle Bin behavior and make protected-path rules visible.
5. **Application storage breakdown:** Explain which folders contribute to an app's size, distinguish measured values from registry estimates, and improve app launch/uninstall status reporting.
6. **Make every setting work:** Implement Windows startup registration and desktop notifications, or remove those options until they have behavior.
7. **Automated tests:** Add tests for category mapping, index filtering, protected deletion paths, duplicate detection, and backup copying before expanding destructive actions.
8. **Windows distribution:** Create a tested installer or packaged release with a bundled runtime/dependencies, version information, and upgrade/uninstall support.

## Development

Compile the application:

```powershell
mvn clean compile
```

Run the application:

```powershell
mvn compile org.codehaus.mojo:exec-maven-plugin:3.5.0:java "-Dexec.mainClass=com.filevault.Main"
```

Run Maven tests:

```powershell
mvn test
```

There are currently no Java test source files under `src/test`.

## Project structure

```text
src/
  main/
    java/com/filevault/
      Main.java             Application entry point and look-and-feel setup
      MainFrame.java        Main window and page navigation
      AppState.java         Index, app discovery, settings, backups, and shared state
      DashboardPanel.java   Storage overview
      FilesPanel.java       Drive/folder/file browser
      AppsPanel.java        Installed-app browser
      CategoriesPanel.java  Category summary and category file lists
      DuplicatesPanel.java  Duplicate scan and results
      BackupPanel.java      Backup creation
      SettingsPanel.java    Preferences
      SidebarPanel.java     Navigation
      HeaderPanel.java      Page header and scan status
      AppStyle.java         Shared typography
      AppIcon.java          Navigation icons
      AppLogo.java          Loads the FileVault logo from application resources
    resources/com/filevault/
      filevault-logo.png    Application icon and sidebar logo
pom.xml                     Maven configuration and FlatLaf dependency
```

## Troubleshooting

### `NoClassDefFoundError` for `com.formdev.flatlaf.FlatDarkLaf`

The compiled classes directory does not contain Maven dependencies. Start the app with the Maven command in [Quick start](#quick-start), or use a runtime classpath that includes FlatLaf.

### No files appear

Check that indexing has finished, that the files are at least 1 MiB, and that their folders are not excluded system locations. Inaccessible paths are skipped. You can add a specific folder with **+ Add folder**.

### The app looks like it is still scanning

Indexing can take a while on large drives, and the current implementation does not have a pause or cancel action. The index is rebuilt each time the app starts.

### App size is missing or looks incorrect

FileVault uses the install folder size when it can measure that folder; otherwise it may use the registry's estimate. Per-user AppData and cache storage are excluded.

## License

This project does not currently declare a license. Add a `LICENSE` file before distributing or accepting contributions under specific reuse terms.
