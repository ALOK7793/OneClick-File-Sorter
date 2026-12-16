# OneClick File Sorter

A Windows-oriented Java desktop file manager built with Java Swing. It provides a graphical file browser, file organization actions, duplicate-file review, search tools, and Linux-style commands that operate on local files through Java APIs.

> **Runtime requirement:** Java 21 or newer. The source uses Java 21 APIs.

## Features

- Browse folders and navigate through directory history.
- Quick access to Desktop, Downloads, and Pictures.
- Organize common file categories, including photos, videos, PDFs, office documents, archives, software, music, and images.
- Search files by name or extension.
- Detect duplicate files and review duplicate candidates.
- Copy, move, and organize matching search results.
- Undo supported sort and search operations using operation history.
- Display progress and allow supported transfers to be stopped.
- Work offline; file processing is performed locally.

## Screenshots

### Main Interface
![OneClick File Sorter main interface](screenshots/main-interface.jpg)

### Copy Preview
The preview lists source and destination paths and shows duplicate handling before copying.
![Copy preview](screenshots/copy-preview.jpg)

### PDF Category
![PDF category view](screenshots/pdf-category.jpg)

### Empty-Folder Cleanup
![Empty-folder cleanup](screenshots/empty-folder-cleanup.jpg)

## Linux-style command interface

The command field accepts application commands such as:

| Command | Purpose |
|---|---|
| `pwd` | Show the current folder |
| `ls [folder]` | List files |
| `cd <folder>` | Change folder |
| `mkdir <folder>` | Create a folder |
| `touch <file>` | Create a file or update its timestamp |
| `cp <source> <destination>` | Copy a file or folder |
| `mv <source> <destination>` | Move or rename a file/folder |
| `rm <file-or-directory>` | Delete after confirmation |
| `cat <file>` | Display a small text file |
| `find <name-text>` | Search below the current folder |
| `sort-camera-photos` | Organize matching camera photos |
| `sort-camera-videos` | Organize matching camera videos |
| `sort-all` | Organize supported file categories |
| `final-sort` | Run camera sorting followed by other category sorting |
| `sort-date <yyyymmdd> [dir]` | Sort matching dated photos |
| `undo-last-sort` | Undo the most recent supported sort |
| `delete-empty-folders` | Delete empty folders below the current folder |
| `search-name <pattern>` | Search by name pattern |
| `search-iname <pattern>` | Case-insensitive name search |
| `search-ext <extension>` | Search by extension |
| `copy-name <pattern> <dir>` | Copy files matching a name pattern |
| `clear` | Clear command output |
| `help` | Show in-app help |

Use quotes around names containing spaces, for example: `mkdir "My Folder"`.

## Build from source

Requirements:
- JDK 21 or newer
- Apache Maven 3.9 or newer

Clone the repository, then run:

```bash
mvn clean package
```

Run the generated JAR:

```bash
java -jar target/oneclick-file-sorter-1.0.0.jar
```

The application icon and file-type images are stored in `src/main/resources/assets`.


## Safety Notes

- Review the selected folder before running bulk organization actions.
- The `rm` command moves the selected file or directory to the Windows Recycle Bin after confirmation.
- File deletion and duplicate-removal operations use the application's supported deletion behavior.
- Review copy and move previews before confirming bulk operations.
- Keep backups of important files before performing large-scale file operations.


## Windows Security Notice

OneClick File Sorter is currently distributed without a
verified code-signing certificate.
As a result, Windows SmartScreen may display an
"Unknown publisher" or similar warning when launching
the installer.

This warning can occur with unsigned software and does
not by itself indicate that the application is malicious.
Download the application only from this official GitHub
repository and review the file before running it.
The application is provided as-is.


## Repository contents

```text
OneClick-File-Sorter/
├── screenshots/
│   ├── main-interface.jpg
│   ├── copy-preview.jpg
│   ├── pdf-category.jpg
│   └── empty-folder-cleanup.jpg
├── src/
│   └── main/
│       ├── java/
│       │   └── FileManagerApp.java
│       └── resources/
│           └── assets/
├── .gitignore
├── pom.xml
└── README.md
```

## Author

Designed and developed by **Alok**.


## License

Copyright (c) 2026 Alok. All rights reserved.

This project is publicly available for viewing and evaluation.
No permission is granted to copy, modify, redistribute, or
commercially use this software without prior written permission
from the copyright owner.

