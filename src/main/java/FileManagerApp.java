import javax.swing.*;
import javax.swing.border.AbstractBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;
import javax.swing.plaf.basic.BasicProgressBarUI;
import javax.swing.plaf.basic.BasicScrollBarUI;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.FileVisitResult;
import java.nio.file.SimpleFileVisitor;
import java.security.MessageDigest;
import java.text.DecimalFormat;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

public class FileManagerApp extends JFrame {
    private static final Color APP_BACKGROUND = new Color(0x16, 0x18, 0x1d);
    private static final Color PANEL_BACKGROUND = new Color(0x24, 0x26, 0x2b);
    private static final Color CARD_BACKGROUND = new Color(0x2a, 0x2d, 0x34);
    private static final Color SELECTED_GREEN = new Color(0x23, 0x80, 0x3f);
    private static final Color SIDEBAR_HOVER_GREEN = new Color(0x58, 0xc9, 0x7e, 150);
    private static final Color PRIMARY_GREEN = new Color(0x23, 0x80, 0x3f);
    private static final Color DEEP_GREEN = new Color(0x1a, 0x5f, 0x32);
    private static final Color BORDER_COLOR = new Color(0x3a, 0x3e, 0x47);
    private static final Color TEXT_DARK = new Color(0xf0, 0xf2, 0xf5);
    private static final Color TEXT_MUTED = new Color(0xc3, 0xca, 0xd5);
    private static final Color WARNING_YELLOW = new Color(246, 178, 45);
    private static final Color DANGER_RED = new Color(255, 99, 99);
    private static final String SEARCH_PLACEHOLDER = "Search your files here";
    private static final int MAX_UNDO_BATCHES = 5;
    private static final String[] APPLE_STYLE_FONTS = {
            "Segoe UI",
            "Segoe UI Variable Text",
            "Segoe UI Variable",
            "Arial"
    };

    private final JTextField commandField = new JTextField();
    private final JTextField searchField = new JTextField();
    private final JTextArea outputArea = new JTextArea();
    private final JPanel breadcrumbPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
    private final JLabel detailTitleLabel = new JLabel("Camera photos");
    private final JTextArea detailTextArea = new JTextArea();
    private final JLabel statusLabel = new JLabel("Ready");
    private final JLabel fileSummaryLabel = new JLabel();
    private final JProgressBar progressBar = new JProgressBar();
    private JPanel contextualActionBar;
    private JButton undoSortButton;
    private JButton stopButton;
    private SwingWorker<TransferResult, Integer> activeTransfer;
    private volatile boolean stopTransferRequested;
    private int hoveredFileRow = -1;
    private Rectangle normalWindowBounds;
    private boolean windowMaximized;
    private final DefaultTableModel tableModel = new ReadOnlyTableModel("Name", "Date modified", "Type", "Size");
    private final JTable fileTable = new JTable(tableModel);
    private final DateTimeFormatter dateFormatter =
            DateTimeFormatter.ofPattern("dd-MM-yyyy hh:mm a", Locale.US);
    private Path currentDir = defaultDirectory();
    private List<Path> currentSearchMatches = new ArrayList<>();
    private List<DuplicateGroup> duplicateGroups = new ArrayList<>();
    private boolean organizeAllResultsActive;
    private final List<Path> navigationHistory = new ArrayList<>();
    private final List<Path> fileTablePaths = new ArrayList<>();
    private final Map<String, Icon> assetIconCache = new HashMap<>();
    private int navigationIndex = -1;
    private Path lastRenderedDirectory;
    private boolean navigatingHistory;

    public static void main(String[] args) {
        try {
            UIManager.setLookAndFeel("javax.swing.plaf.nimbus.NimbusLookAndFeel");
        } catch (Exception ignored) {
            // Use the default look and feel if Nimbus is not available.
        }
        SwingUtilities.invokeLater(() -> {
            FileManagerApp app = new FileManagerApp();
            app.setVisible(true);
        });
    }

    public FileManagerApp() {
        super("OneClick File Sorter");
        setUndecorated(true);
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        java.net.URL appIconResource = FileManagerApp.class.getResource("/assets/app_icon.png");
        if (appIconResource != null) {
            setIconImage(new ImageIcon(appIconResource).getImage());
        } else if (Files.exists(Paths.get("assets", "app_icon.png"))) {
            setIconImage(new ImageIcon(Paths.get("assets", "app_icon.png").toString()).getImage());
        }
        setMinimumSize(new Dimension(900, 640));
        setLocationRelativeTo(null);

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(APP_BACKGROUND);
        root.setBorder(new EmptyBorder(0, 0, 0, 0));
        setContentPane(root);
        root.add(createTitleBar(), BorderLayout.NORTH);
        JPanel appContent = new JPanel(new BorderLayout());
        appContent.setBackground(APP_BACKGROUND);
        root.add(appContent, BorderLayout.CENTER);

        JPanel topPanel = new JPanel(new BorderLayout(0, 10));
        topPanel.setOpaque(false);
        JPanel headerPanel = new JPanel(new BorderLayout(12, 4));
        headerPanel.setOpaque(false);
        JPanel titlePanel = new JPanel(new GridLayout(2, 1, 0, 2));
        titlePanel.setOpaque(false);
        JLabel titleLabel = new JLabel("OneClick File Sorter");
        titleLabel.setForeground(TEXT_DARK);
        titleLabel.setFont(uiFont(Font.BOLD, 22f));
        JLabel subtitleLabel = new JLabel("Organize your files safely, right on your PC");
        subtitleLabel.setForeground(new Color(191, 213, 238));
        subtitleLabel.setFont(uiFont(Font.PLAIN, 13f));
        titlePanel.add(titleLabel);
        titlePanel.add(subtitleLabel);
        headerPanel.add(titlePanel, BorderLayout.WEST);
        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        toolbar.setOpaque(false);
        JButton toolbarBackButton = iconButton("Back", new ActionIcon("back", new Color(170, 198, 224)));
        JButton toolbarForwardButton = iconButton("Forward", new ActionIcon("forward", new Color(170, 198, 224)));
        JButton toolbarUpButton = iconButton("Up", new ActionIcon("up", new Color(170, 198, 224)));
        JButton toolbarRefreshButton = iconButton("Refresh", new ActionIcon("refresh", new Color(170, 198, 224)));
        JButton toolbarChooseButton = secondaryButton("Choose Folder", new ActionIcon("folder", new Color(255, 195, 66)));
        JButton toolbarDownloadsButton = iconButton("Downloads", new ActionIcon("download", new Color(90, 169, 230)));
        JButton toolbarPicturesButton = iconButton("Pictures", new ActionIcon("image", new Color(78, 194, 145)));
        JButton toolbarDesktopButton = iconButton("Desktop", new ActionIcon("desktop", new Color(90, 169, 230)));
        toolbar.add(toolbarBackButton);
        toolbar.add(toolbarForwardButton);
        toolbar.add(toolbarUpButton);
        toolbar.add(toolbarRefreshButton);
        toolbar.add(toolbarChooseButton);
        toolbar.add(toolbarDesktopButton);
        toolbar.add(toolbarDownloadsButton);
        toolbar.add(toolbarPicturesButton);
        for (Component component : toolbar.getComponents()) {
            if (component instanceof JButton button) {
                compactToolbarButton(button);
            }
        }
        breadcrumbPanel.setOpaque(true);
        breadcrumbPanel.setBackground(CARD_BACKGROUND);
        breadcrumbPanel.setBorder(new EmptyBorder(7, 10, 7, 10));
        topPanel.add(breadcrumbPanel, BorderLayout.NORTH);
        // The explorer address bar belongs to the file pane, below the title bar.

        fileTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        TableRowSorter<DefaultTableModel> fileSorter = new TableRowSorter<>(tableModel);
        fileSorter.setComparator(2, (left, right) -> compareFileTypes(left.toString(), right.toString()));
        fileSorter.setComparator(3, (left, right) -> compareFileSizes(left.toString(), right.toString()));
        fileTable.setRowSorter(fileSorter);
        fileTable.setDefaultRenderer(Object.class, new HoverTableCellRenderer());
        fileTable.setFont(uiFont(Font.PLAIN, 16f));
        fileTable.setRowHeight(38);
        fileTable.setShowGrid(false);
        fileTable.setIntercellSpacing(new Dimension(0, 0));
        fileTable.setBackground(APP_BACKGROUND);
        fileTable.setForeground(TEXT_DARK);
        fileTable.setSelectionBackground(CARD_BACKGROUND);
        fileTable.setSelectionForeground(TEXT_DARK);
        fileTable.getTableHeader().setOpaque(true);
        fileTable.getTableHeader().setBackground(PANEL_BACKGROUND);
        fileTable.getTableHeader().setForeground(TEXT_DARK);
        fileTable.getTableHeader().setBorder(BorderFactory.createMatteBorder(0, 0, 2, 0, PRIMARY_GREEN));
        fileTable.getTableHeader().setFont(uiFont(Font.PLAIN, 18f));
        fileTable.getTableHeader().setPreferredSize(new Dimension(0, 45));
        for (int column = 0; column < fileTable.getColumnCount(); column++) {
            fileTable.getColumnModel().getColumn(column).setHeaderRenderer(new DarkHeaderRenderer());
        }
        fileTable.getColumnModel().getColumn(0).setCellRenderer(new FileNameRenderer());
        fileTable.getColumnModel().getColumn(2).setCellRenderer(new FileTypeRenderer());
        fileTable.getColumnModel().getColumn(0).setPreferredWidth(435);
        fileTable.getColumnModel().getColumn(1).setPreferredWidth(257);
        fileTable.getColumnModel().getColumn(2).setPreferredWidth(329);
        fileTable.getColumnModel().getColumn(3).setPreferredWidth(152);
        fileTable.addMouseMotionListener(new java.awt.event.MouseMotionAdapter() {
            @Override
            public void mouseMoved(MouseEvent event) {
                int row = fileTable.rowAtPoint(event.getPoint());
                if (hoveredFileRow != row) {
                    hoveredFileRow = row;
                    fileTable.repaint();
                }
            }
        });
        fileTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseExited(MouseEvent event) {
                hoveredFileRow = -1;
                fileTable.repaint();
            }
        });
        JScrollPane tableScroll = new JScrollPane(fileTable);
        tableScroll.setBorder(BorderFactory.createEmptyBorder());
        tableScroll.getViewport().setBackground(APP_BACKGROUND);
        styleScrollBars(tableScroll);

        outputArea.setEditable(false);
        outputArea.setLineWrap(true);
        outputArea.setWrapStyleWord(true);
        outputArea.setFont(uiFont(Font.PLAIN, 13f));
        outputArea.setMargin(new Insets(8, 10, 8, 10));
        outputArea.setBackground(PANEL_BACKGROUND);
        outputArea.setForeground(new Color(176, 206, 229));
        outputArea.setCaretColor(TEXT_DARK);
        JScrollPane outputScroll = new JScrollPane(outputArea);
        outputScroll.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER_COLOR),
                BorderFactory.createEmptyBorder(8, 8, 8, 8)));
        outputScroll.setPreferredSize(new Dimension(220, 150));
        styleScrollBars(outputScroll);

        JPanel operationsPanel = new JPanel();
        operationsPanel.setLayout(new BoxLayout(operationsPanel, BoxLayout.Y_AXIS));
        operationsPanel.setBackground(APP_BACKGROUND);
        operationsPanel.setBorder(new EmptyBorder(20, 0, 20, 18));
        operationsPanel.add(sectionLabel("FILE OPERATIONS"));

        JButton cameraPhotoButton = menuButton("Camera Photos", false, new ActionIcon("camera", new Color(78, 169, 255)));
        JButton cameraVideoButton = menuButton("Camera Videos", false, new ActionIcon("play", new Color(90, 169, 230)));
        JButton pdfButton = menuButton("PDF Documents", false, new ActionIcon("pdf", new Color(255, 91, 91)));
        JButton softwareButton = menuButton("Software", false, assetIcon("exe.png"));
        JButton officeDocumentsButton = menuButton("Office Documents", false, new ActionIcon("document", new Color(90, 169, 230)));
        JButton compressedFilesButton = menuButton("Archive Files", false, assetIcon("rar.png"));
        JButton duplicateFilesButton = menuButton("Duplicate Files", false,
                new ActionIcon("copy", new Color(177, 137, 244)));
        JButton musicButton = menuButton("Music Files", false, new ActionIcon("music", new Color(218, 115, 255)));
        JButton videoButton = menuButton("Video Files", false, new ActionIcon("play", new Color(90, 169, 230)));
        JButton imageButton = menuButton("Image Files", false, new ActionIcon("image", new Color(78, 194, 145)));
        JButton sortAllButton = menuButton("Organize All Files", false, new ActionIcon("organize", new Color(75, 206, 127)));
        undoSortButton = menuButton("Undo Last Sort", false, new ActionIcon("undo", new Color(170, 198, 224)));
        JButton undoHistoryButton = linkButton("Undo History", new ActionIcon("history", new Color(170, 198, 224)));
        operationsPanel.add(cameraPhotoButton);
        operationsPanel.add(cameraVideoButton);
        operationsPanel.add(pdfButton);
        operationsPanel.add(softwareButton);
        operationsPanel.add(officeDocumentsButton);
        operationsPanel.add(compressedFilesButton);
        operationsPanel.add(musicButton);
        operationsPanel.add(videoButton);
        operationsPanel.add(imageButton);
        operationsPanel.add(sortAllButton);
        operationsPanel.add(duplicateFilesButton);
        operationsPanel.add(undoSortButton);
        operationsPanel.add(undoHistoryButton);
        operationsPanel.add(Box.createVerticalStrut(20));
        operationsPanel.add(sectionLabel("SEARCH FILES"));

        styleTextField(searchField);
        searchField.setText(SEARCH_PLACEHOLDER);
        searchField.setForeground(TEXT_MUTED);
        searchField.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override
            public void focusGained(java.awt.event.FocusEvent event) {
                if (SEARCH_PLACEHOLDER.equals(searchField.getText())) {
                    searchField.setText("");
                    searchField.setForeground(TEXT_DARK);
                }
            }

            @Override
            public void focusLost(java.awt.event.FocusEvent event) {
                if (searchField.getText().isBlank()) {
                    searchField.setText(SEARCH_PLACEHOLDER);
                    searchField.setForeground(TEXT_MUTED);
                }
            }
        });
        searchField.setToolTipText("Search files by name");
        JButton searchFilesButton = linkButton("Search files", new ActionIcon("search", new Color(90, 169, 230)));
        JButton moveFoundButton = linkButton("Move", new ActionIcon("move", new Color(73, 196, 109)));
        JButton copyFoundButton = linkButton("Copy", new ActionIcon("copy", new Color(90, 169, 230)));
        JButton undoSearchButton = linkButton("Undo Search Action", new ActionIcon("undo", new Color(90, 169, 230)));
        operationsPanel.add(searchFilesButton);
        operationsPanel.add(moveFoundButton);
        operationsPanel.add(copyFoundButton);
        operationsPanel.add(undoSearchButton);

        operationsPanel.add(Box.createVerticalStrut(4));
        JButton emptyFoldersButton = linkButton("Delete Empty Folders", new ActionIcon("trash", DANGER_RED));
        emptyFoldersButton.setForeground(DANGER_RED);
        operationsPanel.add(emptyFoldersButton);
        JLabel madeByLabel = new JLabel("<html>&lt;/&gt;&nbsp;&nbsp;Made with <font color='#ef5350' size='+2'>&#9829;</font> by Alok</html>");
        madeByLabel.setForeground(new Color(230, 235, 242));
        madeByLabel.setFont(uiFont(Font.BOLD, 12f));
        madeByLabel.setHorizontalAlignment(SwingConstants.LEFT);
        madeByLabel.setBorder(new EmptyBorder(6, 24, 6, 0));
        madeByLabel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        madeByLabel.setToolTipText("About OneClick File Sorter");
        madeByLabel.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                showAboutDialog();
            }

            @Override
            public void mouseEntered(MouseEvent event) {
                madeByLabel.setForeground(Color.WHITE);
            }

            @Override
            public void mouseExited(MouseEvent event) {
                madeByLabel.setForeground(new Color(230, 235, 242));
            }
        });
        operationsPanel.add(Box.createVerticalStrut(8));
        JPanel madeByRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        madeByRow.setOpaque(false);
        madeByRow.setAlignmentX(Component.CENTER_ALIGNMENT);
        madeByRow.setPreferredSize(new Dimension(285, 38));
        madeByRow.setMaximumSize(new Dimension(285, 38));
        madeByRow.add(madeByLabel);
        operationsPanel.add(madeByRow);

        JScrollPane operationsScroll = new JScrollPane(operationsPanel);
        operationsScroll.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, BORDER_COLOR));
        operationsScroll.setPreferredSize(new Dimension(343, 560));
        operationsScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        operationsScroll.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
        operationsScroll.getViewport().setBackground(APP_BACKGROUND);
        operationsScroll.getVerticalScrollBar().setUnitIncrement(16);
        operationsScroll.getVerticalScrollBar().setBackground(APP_BACKGROUND);
        styleScrollBars(operationsScroll);

        JPanel detailsPanel = new JPanel(new BorderLayout(0, 18));
        detailsPanel.setBackground(APP_BACKGROUND);
        detailsPanel.setBorder(new EmptyBorder(20, 18, 20, 0));
        detailsPanel.setPreferredSize(new Dimension(260, 560));
        detailsPanel.add(sectionLabel("OPERATION DETAILS"), BorderLayout.NORTH);
        JPanel detailContent = new JPanel(new BorderLayout(0, 16));
        detailContent.setOpaque(false);
        JPanel detailCard = new JPanel(new BorderLayout(0, 12));
        detailCard.setOpaque(true);
        detailCard.setBackground(CARD_BACKGROUND);
        detailCard.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER_COLOR),
                new EmptyBorder(16, 16, 16, 16)));
        detailTitleLabel.setForeground(TEXT_DARK);
        detailTitleLabel.setFont(uiFont(Font.BOLD, 16f));
        detailTextArea.setEditable(false);
        detailTextArea.setLineWrap(true);
        detailTextArea.setWrapStyleWord(true);
        detailTextArea.setOpaque(true);
        detailTextArea.setBackground(CARD_BACKGROUND);
        detailTextArea.setForeground(TEXT_DARK);
        detailTextArea.setCaretColor(TEXT_DARK);
        detailTextArea.setBorder(BorderFactory.createEmptyBorder());
        detailTextArea.setFont(uiFont(Font.PLAIN, 14f));
        detailTextArea.setMargin(new Insets(2, 0, 2, 0));
        detailCard.add(detailTitleLabel, BorderLayout.NORTH);
        detailCard.add(detailTextArea, BorderLayout.CENTER);
        detailContent.add(detailCard, BorderLayout.NORTH);
        detailContent.add(outputScroll, BorderLayout.CENTER);
        detailsPanel.add(detailContent, BorderLayout.CENTER);

        JPanel explorerHeader = new JPanel(new BorderLayout(0, 10));
        explorerHeader.setOpaque(false);
        explorerHeader.add(breadcrumbPanel, BorderLayout.NORTH);
        explorerHeader.add(toolbar, BorderLayout.CENTER);

        JPanel filesPanel = new JPanel(new BorderLayout(0, 12));
        filesPanel.setBackground(APP_BACKGROUND);
        filesPanel.setBorder(new EmptyBorder(7, 12, 20, 20));
        filesPanel.add(explorerHeader, BorderLayout.NORTH);
        filesPanel.add(tableScroll, BorderLayout.CENTER);

        contextualActionBar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        contextualActionBar.setOpaque(false);
        JButton contextCopyButton = iconButton("Copy files", new ActionIcon("copy", new Color(170, 198, 224)));
        JButton contextMoveButton = iconButton("Move files", new ActionIcon("move", new Color(90, 169, 230)));
        compactToolbarButton(contextCopyButton);
        compactToolbarButton(contextMoveButton);
        contextCopyButton.addActionListener(e -> {
            try {
                if (organizeAllResultsActive) {
                    copyOrganizeAllResults();
                } else {
                    copyFoundSearchResults();
                }
            } catch (IOException ex) {
                append("Copy error: " + ex.getMessage());
            }
        });
        contextMoveButton.addActionListener(e -> {
            try {
                if (organizeAllResultsActive) {
                    moveOrganizeAllResults();
                } else {
                    moveFoundSearchResults();
                }
            } catch (IOException ex) {
                append("Move error: " + ex.getMessage());
            }
        });
        contextualActionBar.add(contextCopyButton);
        contextualActionBar.add(contextMoveButton);
        contextualActionBar.setVisible(false);
        filesPanel.add(contextualActionBar, BorderLayout.SOUTH);

        JPanel workspacePanel = new JPanel(new BorderLayout());
        workspacePanel.setBackground(APP_BACKGROUND);
        workspacePanel.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, BORDER_COLOR));
        workspacePanel.add(operationsScroll, BorderLayout.WEST);
        workspacePanel.add(filesPanel, BorderLayout.CENTER);
        appContent.add(workspacePanel, BorderLayout.CENTER);

        progressBar.setStringPainted(true);
        progressBar.setString("Ready");
        progressBar.setStringPainted(false);
        progressBar.setForeground(new Color(38, 159, 235));
        progressBar.setBackground(new Color(35, 42, 50));
        progressBar.setBorderPainted(false);
        progressBar.setPreferredSize(new Dimension(0, 10));
        progressBar.setUI(new ThinProgressBarUI());
        JPanel statusPanel = new JPanel(new BorderLayout(8, 8));
        statusPanel.setBackground(APP_BACKGROUND);
        statusLabel.setForeground(TEXT_MUTED);
        statusLabel.setFont(uiFont(Font.PLAIN, 13f));
        statusPanel.add(statusLabel, BorderLayout.WEST);
        JPanel progressContainer = new JPanel(new GridBagLayout());
        progressContainer.setOpaque(false);
        GridBagConstraints progressConstraints = new GridBagConstraints();
        progressConstraints.fill = GridBagConstraints.HORIZONTAL;
        progressConstraints.weightx = 1.0;
        progressConstraints.anchor = GridBagConstraints.CENTER;
        progressContainer.add(progressBar, progressConstraints);
        stopButton = new JButton("STOP");
        stopButton.setForeground(new Color(28, 24, 22));
        stopButton.setBackground(new Color(116, 58, 52));
        stopButton.setOpaque(true);
        stopButton.setContentAreaFilled(true);
        stopButton.setFocusPainted(false);
        stopButton.setBorder(new RoundedBorder(new Color(82, 33, 31), 1, 12));
        stopButton.setFont(uiFont(Font.BOLD, 11f));
        stopButton.setPreferredSize(new Dimension(68, 24));
        stopButton.setMaximumSize(new Dimension(68, 24));
        stopButton.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent event) {
                if (stopButton.isEnabled()) {
                    stopButton.setBackground(new Color(141, 76, 68));
                }
            }

            @Override
            public void mouseExited(MouseEvent event) {
                stopButton.setBackground(new Color(116, 58, 52));
            }
        });
        stopButton.setEnabled(false);
        stopButton.addActionListener(e -> stopActiveTransfer());
        JPanel progressArea = new JPanel(new BorderLayout(10, 0));
        progressArea.setOpaque(false);
        progressArea.add(progressContainer, BorderLayout.CENTER);
        progressArea.add(stopButton, BorderLayout.EAST);
        statusPanel.add(progressArea, BorderLayout.CENTER);
        fileSummaryLabel.setForeground(TEXT_DARK);
        fileSummaryLabel.setFont(uiFont(Font.PLAIN, 13f));
        JPanel footerRight = new JPanel(new BorderLayout(14, 0));
        footerRight.setOpaque(false);
        footerRight.add(fileSummaryLabel, BorderLayout.CENTER);
        statusPanel.add(footerRight, BorderLayout.EAST);
        appContent.add(statusPanel, BorderLayout.SOUTH);

        commandField.addActionListener(this::runCommand);
        toolbarBackButton.addActionListener(e -> navigateBack());
        toolbarForwardButton.addActionListener(e -> navigateForward());
        toolbarUpButton.addActionListener(e -> runBuiltIn("cd .."));
        toolbarRefreshButton.addActionListener(e -> refreshFiles());
        toolbarChooseButton.addActionListener(e -> chooseFolder());
        toolbarDesktopButton.addActionListener(e -> openPresetFolder("Desktop"));
        toolbarDownloadsButton.addActionListener(e -> openPresetFolder("Downloads"));
        toolbarPicturesButton.addActionListener(e -> openPresetFolder("Pictures"));
        cameraPhotoButton.addActionListener(e -> runCategoryPatternSearch("Camera photos",
                "Finds camera photo files under the selected folder.",
                "IMG*.jpg", "IMG*.jpeg", "DSC*.jpeg", "DSC*.jpg"));
        cameraVideoButton.addActionListener(e -> runCategoryPatternSearch("Camera videos",
                "Finds camera video files under the selected folder.",
                "VID*.MPEG-4", "VID*.mp4"));
        pdfButton.addActionListener(e -> runCategoryExtensionSearch("PDF Documents",
                "Finds PDF documents under the selected folder.", "pdf"));
        softwareButton.addActionListener(e -> runCategoryExtensionSearch("Software",
                "Finds software and disk-image files under the selected folder.",
                "exe", "msi", "deb", "apk", "iso"));
        officeDocumentsButton.addActionListener(e -> runCategoryExtensionSearch("Office Documents",
                "Finds office documents and spreadsheets under the selected folder.",
                "doc", "docx", "xls", "xlsx", "ppt", "pptx", "csv"));
        compressedFilesButton.addActionListener(e -> {
            try {
                searchCompressedFiles();
            } catch (IOException ex) {
                append("Compressed file search error: " + ex.getMessage());
            }
        });
        musicButton.addActionListener(e -> runCategoryExtensionSearch("Music Files",
                "Finds audio files under the selected folder.",
                "mp3", "wav", "flac", "m4a", "aac", "ogg", "wma"));
        videoButton.addActionListener(e -> runCategoryExtensionSearch("Video Files",
                "Finds video files under the selected folder.",
                "mp4", "mov", "avi", "wmv", "mkv", "flv", "mpeg", "mpg", "3gp", "webm"));
        imageButton.addActionListener(e -> runCategoryExtensionSearch("Image Files",
                "Finds image files under the selected folder.",
                "jpg", "jpeg", "png", "gif", "bmp"));
        sortAllButton.addActionListener(e -> runAllCategorySearch());
        duplicateFilesButton.addActionListener(e -> findDuplicateFiles());
        searchFilesButton.addActionListener(e -> promptSearch());
        moveFoundButton.addActionListener(e -> {
            try {
                moveFoundSearchResults();
            } catch (IOException ex) {
                append("Move error: " + ex.getMessage());
            }
        });
        copyFoundButton.addActionListener(e -> {
            try {
                copyFoundSearchResults();
            } catch (IOException ex) {
                append("Copy error: " + ex.getMessage());
            }
        });
        undoSearchButton.addActionListener(e -> {
            try {
                undoLastSearchAction();
            } catch (IOException ex) {
                append("Undo search error: " + ex.getMessage());
            }
        });
        searchField.addActionListener(e -> {
            try {
                findFromSearchBar();
            } catch (IOException ex) {
                append("Search error: " + ex.getMessage());
            }
        });
        undoSortButton.addActionListener(e -> runBuiltIn("undo-last-sort"));
        undoHistoryButton.addActionListener(e -> showOperationHistory());
        emptyFoldersButton.addActionListener(e -> runBuiltIn("delete-empty-folders"));
        fileTable.addMouseListener(new OpenDirectoryMouseListener(this));
        fileTable.addMouseListener(new FileContextMouseListener(this));

        setOperationDetails("Camera photos",
                "Finds camera photo files and moves them into a new, neatly named Camera Photo folder.\n\n- Preview changes before moving files");
        refreshFiles();
        installResizeSupport(root);
    }

    private static Path defaultDirectory() {
        Path desktop = Paths.get(System.getProperty("user.home"), "Desktop")
                .toAbsolutePath().normalize();
        return Files.isDirectory(desktop)
                ? desktop
                : Paths.get(System.getProperty("user.home")).toAbsolutePath().normalize();
    }

    private void runBuiltIn(String command) {
        commandField.setText(command);
        runCommand(new ActionEvent(commandField, ActionEvent.ACTION_PERFORMED, command));
    }

    private Font uiFont(int style, float size) {
        Set<String> availableFamilies = Set.of(GraphicsEnvironment
                .getLocalGraphicsEnvironment()
                .getAvailableFontFamilyNames());
        for (String family : APPLE_STYLE_FONTS) {
            if (availableFamilies.contains(family)) {
                return new Font(family, style, Math.round(size)).deriveFont(style, size);
            }
        }
        return UIManager.getFont("Label.font").deriveFont(style, size);
    }

    private void styleScrollBars(JScrollPane scrollPane) {
        scrollPane.getVerticalScrollBar().setUI(new PremiumScrollBarUI());
        scrollPane.getHorizontalScrollBar().setUI(new PremiumScrollBarUI());
        scrollPane.getVerticalScrollBar().setPreferredSize(new Dimension(12, 0));
        scrollPane.getHorizontalScrollBar().setPreferredSize(new Dimension(0, 12));
    }

    private class DarkHeaderRenderer extends DefaultTableCellRenderer {
        private DarkHeaderRenderer() {
            setOpaque(true);
            setHorizontalAlignment(SwingConstants.LEFT);
            setBorder(BorderFactory.createMatteBorder(0, 0, 1, 1, new Color(74, 82, 94)));
            setFont(uiFont(Font.BOLD, 13f));
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                        boolean focused, int row, int column) {
            JLabel label = (JLabel) super.getTableCellRendererComponent(
                    table, value, selected, focused, row, column);
            label.setOpaque(true);
            label.setBackground(new Color(43, 49, 58));
            label.setForeground(TEXT_DARK);
            label.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 0, 2, 1, PRIMARY_GREEN),
                    new EmptyBorder(0, 10, 0, 10)));
            return label;
        }
    }

    private class HoverTableCellRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                        boolean focused, int row, int column) {
            JLabel label = (JLabel) super.getTableCellRendererComponent(
                    table, value, selected, focused, row, column);
            applyFileRowAppearance(label, table, selected, row);
            return label;
        }
    }

    private void applyFileRowAppearance(JLabel label, JTable table, boolean selected, int row) {
        label.setOpaque(true);
        if (selected) {
            label.setBackground(CARD_BACKGROUND);
            label.setForeground(TEXT_DARK);
        } else if (row == hoveredFileRow) {
            label.setBackground(new Color(31, 43, 56));
            label.setForeground(TEXT_DARK);
        } else {
            label.setBackground(APP_BACKGROUND);
            label.setForeground(TEXT_DARK);
        }
    }

    private static class RoundedBorder extends AbstractBorder {
        private final Color color;
        private final int thickness;
        private final int radius;

        private RoundedBorder(Color color, int thickness, int radius) {
            this.color = color;
            this.thickness = thickness;
            this.radius = radius;
        }

        @Override
        public void paintBorder(Component component, Graphics graphics,
                                int x, int y, int width, int height) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setColor(color);
            g.setStroke(new BasicStroke(thickness));
            g.drawRoundRect(x + thickness / 2, y + thickness / 2,
                    Math.max(0, width - thickness), Math.max(0, height - thickness),
                    radius, radius);
            g.dispose();
        }

        @Override
        public Insets getBorderInsets(Component component) {
            return new Insets(3, 8, 3, 8);
        }
    }

    private static class PremiumScrollBarUI extends BasicScrollBarUI {
        private final Color track = new Color(22, 28, 36);
        private final Color thumb = new Color(93, 117, 143);
        private final Color thumbHover = new Color(123, 153, 184);

        @Override
        protected void configureScrollBarColors() {
            trackColor = track;
            thumbColor = thumb;
        }

        @Override
        protected JButton createDecreaseButton(int orientation) {
            return zeroButton();
        }

        @Override
        protected JButton createIncreaseButton(int orientation) {
            return zeroButton();
        }

        @Override
        protected void paintThumb(Graphics graphics, JComponent component, Rectangle bounds) {
            if (bounds.isEmpty() || !component.isEnabled()) {
                return;
            }
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(component.isFocusOwner() ? thumbHover : thumb);
            g.fillRoundRect(bounds.x + 2, bounds.y + 2,
                    Math.max(4, bounds.width - 4), Math.max(12, bounds.height - 4), 7, 7);
            g.dispose();
        }

        private JButton zeroButton() {
            JButton button = new JButton();
            button.setPreferredSize(new Dimension(0, 0));
            button.setMinimumSize(new Dimension(0, 0));
            button.setMaximumSize(new Dimension(0, 0));
            return button;
        }
    }

    private static class ThinProgressBarUI extends BasicProgressBarUI {
        @Override
        protected void paintDeterminate(Graphics graphics, JComponent component) {
            JProgressBar progressBar = (JProgressBar) component;
            Insets insets = progressBar.getInsets();
            int width = progressBar.getWidth() - insets.left - insets.right;
            int height = progressBar.getHeight() - insets.top - insets.bottom;
            int amount = getAmountFull(insets, width, height);
            int radius = 0;

            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(progressBar.getBackground());
            g.fillRoundRect(insets.left, insets.top, width, height, radius, radius);
            if (amount > 0) {
                g.setColor(progressBar.getForeground());
                g.fillRoundRect(insets.left, insets.top, Math.min(amount, width), height, radius, radius);
            }
            g.dispose();
        }

        @Override
        public Dimension getPreferredSize(JComponent component) {
            return new Dimension(100, 8);
        }
    }

    private JPanel createTitleBar() {
        JPanel titleBar = new JPanel(new BorderLayout());
        titleBar.setBackground(new Color(30, 34, 40));
        titleBar.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(58, 64, 74)));
        titleBar.setPreferredSize(new Dimension(0, 44));

        JPanel titleContent = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 8));
        titleContent.setOpaque(false);
        titleContent.setBorder(new EmptyBorder(0, 14, 0, 0));
        titleContent.add(new JLabel(new ActionIcon("folder", new Color(255, 195, 66))));
        JLabel title = new JLabel("OneClick File Sorter");
        title.setForeground(TEXT_DARK);
        title.setFont(uiFont(Font.BOLD, 18f));
        titleContent.add(title);
        titleBar.add(titleContent, BorderLayout.WEST);

        JPanel controls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        controls.setOpaque(false);
        JButton minimize = titleBarButton(new ActionIcon("min", TEXT_MUTED, 16));
        JButton maximize = titleBarButton(new ActionIcon("max", TEXT_MUTED, 16));
        JButton close = titleBarButton(new ActionIcon("close", new Color(224, 113, 113), 16));
        minimize.addActionListener(e -> setState(Frame.ICONIFIED));
        maximize.addActionListener(e -> toggleWindowMaximize());
        close.addActionListener(e -> dispose());
        controls.add(minimize);
        controls.add(maximize);
        controls.add(close);
        titleBar.add(controls, BorderLayout.EAST);

        MouseAdapter dragHandler = new MouseAdapter() {
            private Point offset;

            @Override
            public void mousePressed(MouseEvent e) {
                offset = e.getPoint();
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                if (!windowMaximized && offset != null) {
                    Point location = getLocation();
                    setLocation(location.x + e.getX() - offset.x, location.y + e.getY() - offset.y);
                }
            }
        };
        titleBar.addMouseListener(dragHandler);
        titleBar.addMouseMotionListener(dragHandler);
        titleContent.addMouseListener(dragHandler);
        titleContent.addMouseMotionListener(dragHandler);
        title.addMouseListener(dragHandler);
        title.addMouseMotionListener(dragHandler);
        return titleBar;
    }

    private JButton titleBarButton(String text) {
        JButton button = new JButton(text);
        button.setForeground(TEXT_DARK);
        button.setBackground(new Color(30, 34, 40));
        button.setFocusPainted(false);
        button.setBorder(new EmptyBorder(10, 14, 10, 14));
        button.setFont(uiFont(Font.PLAIN, 14f));
        return button;
    }

    private JButton titleBarButton(Icon icon) {
        JButton button = new JButton(icon);
        button.setBackground(new Color(30, 34, 40));
        button.setFocusPainted(false);
        button.setContentAreaFilled(false);
        button.setBorderPainted(false);
        button.setBorder(new EmptyBorder(0, 14, 0, 14));
        button.setPreferredSize(new Dimension(52, 44));
        button.setToolTipText(icon == null ? null : "Window control");
        return button;
    }

    private void toggleWindowMaximize() {
        if (windowMaximized) {
            if (normalWindowBounds != null) {
                setBounds(normalWindowBounds);
            }
            windowMaximized = false;
        } else {
            normalWindowBounds = getBounds();
            setBounds(GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds());
            windowMaximized = true;
        }
    }

    private void installResizeSupport(Container container) {
        WindowResizeHandler handler = new WindowResizeHandler(this);
        container.addMouseListener(handler);
        container.addMouseMotionListener(handler);
        for (Component child : container.getComponents()) {
            if (child instanceof Container childContainer) {
                installResizeSupport(childContainer);
            } else {
                child.addMouseListener(handler);
                child.addMouseMotionListener(handler);
            }
        }
    }

    private class FileNameRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                        boolean focused, int row, int column) {
            JLabel label = (JLabel) super.getTableCellRendererComponent(
                    table, value, selected, focused, row, column);
            String name = value == null ? "" : value.toString();
            Path path = pathForTableModelRow(table.convertRowIndexToModel(row));
            boolean folder = Files.isDirectory(path);
            FileVisual visual = fileVisual(path, folder);

            label.setIcon(visual.icon);
            label.setIconTextGap(12);
            label.setBorder(new EmptyBorder(0, 12, 0, 8));
            label.setFont(uiFont(Font.PLAIN, 15f));
        label.setForeground(TEXT_DARK);
            applyFileRowAppearance(label, table, selected, row);
            label.setHorizontalAlignment(SwingConstants.LEFT);
            return label;
        }
    }

    private class FileTypeRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                        boolean focused, int row, int column) {
            JLabel label = (JLabel) super.getTableCellRendererComponent(
                    table, value, selected, focused, row, column);
            String type = value == null ? "" : value.toString();
            String name = table.getModel().getValueAt(table.convertRowIndexToModel(row), 0).toString();
            Path path = pathForTableModelRow(table.convertRowIndexToModel(row));
            FileVisual visual = fileVisual(path, "Folder".equalsIgnoreCase(type));

            label.setFont(uiFont(Font.PLAIN, 13f));
            label.setForeground(TEXT_DARK);
            label.setBorder(new EmptyBorder(0, 8, 0, 8));
            applyFileRowAppearance(label, table, selected, row);
            return label;
        }
    }

    private Icon assetIcon(String fileName) {
        Icon cached = assetIconCache.get(fileName);
        if (cached != null) {
            return cached;
        }
        ImageIcon icon = null;
        java.net.URL resource = FileManagerApp.class.getResource("/assets/" + fileName);
        if (resource != null) {
            icon = new ImageIcon(resource);
        } else {
            Path assetPath = Paths.get("assets", fileName);
            if (Files.exists(assetPath)) {
                icon = new ImageIcon(assetPath.toString());
            }
        }
        if (icon == null || icon.getIconWidth() <= 0) {
            Icon fallback = new ActionIcon(fileName.startsWith("software") ? "software" : "archive",
                    fileName.startsWith("software") ? new Color(255, 146, 82) : new Color(255, 181, 72));
            assetIconCache.put(fileName, fallback);
            return fallback;
        }
        Image scaled = icon.getImage().getScaledInstance(24, 24, Image.SCALE_SMOOTH);
        Icon scaledIcon = new ImageIcon(scaled);
        assetIconCache.put(fileName, scaledIcon);
        return scaledIcon;
    }

    private FileVisual fileVisual(Path path, boolean folder) {
        if (folder) {
            return new FileVisual(new ActionIcon("folder", new Color(255, 208, 74)), new Color(255, 214, 115));
        }

        String extension = fileExtension(path);
        return switch (extension) {
            case "jpg", "jpeg", "png", "gif", "bmp", "webp" ->
                    new FileVisual(new ActionIcon("image", new Color(78, 194, 145)), new Color(78, 194, 145));
            case "mp4", "mov", "avi", "mkv", "webm", "mpeg", "mpg", "3gp" ->
                    new FileVisual(new ActionIcon("play", new Color(90, 169, 230)), new Color(90, 169, 230));
            case "mp3", "wav", "flac", "m4a", "aac", "ogg", "wma" ->
                    new FileVisual(new ActionIcon("music", new Color(185, 133, 244)), new Color(185, 133, 244));
            case "pdf" -> new FileVisual(new ActionIcon("pdf", new Color(224, 52, 47)), new Color(224, 52, 47));
            case "exe" -> new FileVisual(assetIcon("exe.png"), new Color(78, 169, 255));
            case "apk" -> new FileVisual(assetIcon("apk.png"), new Color(102, 190, 108));
            case "iso" -> new FileVisual(assetIcon("iso.png"), new Color(170, 180, 194));
            case "msi", "deb" -> new FileVisual(assetIcon("software.png"), new Color(255, 146, 82));
            case "rar" -> new FileVisual(assetIcon("rar.png"), new Color(214, 148, 55));
            case "zip", "7z", "tar", "gz", "bz2" ->
                    new FileVisual(assetIcon("archive.png"), new Color(255, 181, 72));
            case "doc", "docx" -> new FileVisual(new ActionIcon("word", new Color(42, 111, 208)), new Color(42, 111, 208));
            case "xls", "xlsx" -> new FileVisual(new ActionIcon("excel", new Color(30, 158, 85)), new Color(30, 158, 85));
            case "ppt", "pptx" -> new FileVisual(new ActionIcon("ppt", new Color(226, 102, 44)), new Color(226, 102, 44));
            default -> new FileVisual(new FileVisualIcon(new Color(190, 202, 216), false), new Color(190, 202, 216));
        };
    }

    private String fileExtension(Path path) {
        String name = path.getFileName() == null ? "" : path.getFileName().toString().toLowerCase(Locale.ROOT);
        int dot = name.lastIndexOf('.');
        return dot > 0 && dot < name.length() - 1 ? name.substring(dot + 1) : "";
    }

    private static class FileVisual {
        private final Icon icon;
        private final Color color;

        private FileVisual(Icon icon, Color color) {
            this.icon = icon;
            this.color = color;
        }
    }

    private static class FileVisualIcon implements Icon {
        private final Color color;
        private final boolean folder;

        private FileVisualIcon(Color color, boolean folder) {
            this.color = color;
            this.folder = folder;
        }

        @Override
        public void paintIcon(Component component, Graphics graphics, int x, int y) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(color);
            if (folder) {
                g.fillRoundRect(x + 1, y + 5, 20, 14, 3, 3);
                g.fillRoundRect(x + 3, y + 2, 9, 6, 2, 2);
            } else {
                g.fillRoundRect(x + 3, y + 1, 16, 20, 3, 3);
                g.setColor(new Color(255, 255, 255, 150));
                g.fillRect(x + 7, y + 7, 8, 2);
                g.fillRect(x + 7, y + 11, 8, 2);
                g.fillRect(x + 7, y + 15, 5, 2);
            }
            g.dispose();
        }

        @Override
        public int getIconWidth() {
            return 22;
        }

        @Override
        public int getIconHeight() {
            return 22;
        }
    }

    private static class ActionIcon implements Icon {
        private final String kind;
        private final Color color;
        private final int iconSize;

        private ActionIcon(String kind, Color color) {
            this(kind, color, 24);
        }

        private ActionIcon(String kind, Color color, int iconSize) {
            this.kind = kind;
            this.color = color;
            this.iconSize = iconSize;
        }

        @Override
        public void paintIcon(Component component, Graphics graphics, int x, int y) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (iconSize != 24) {
                g.translate(x, y);
                g.scale(iconSize / 24.0, iconSize / 24.0);
                x = 0;
                y = 0;
            }
            g.setColor(color);
            g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            switch (kind) {
                case "camera" -> {
                    g.drawRoundRect(x + 2, y + 5, 18, 13, 3, 3);
                    g.drawRect(x + 7, y + 2, 7, 3);
                    g.drawOval(x + 8, y + 8, 6, 6);
                }
                case "video" -> {
                    g.drawRoundRect(x + 2, y + 4, 13, 14, 3, 3);
                    g.drawLine(x + 15, y + 8, x + 20, y + 5);
                    g.drawLine(x + 20, y + 5, x + 20, y + 17);
                    g.drawLine(x + 20, y + 17, x + 15, y + 14);
                }
                case "play" -> {
                    g.fillRoundRect(x + 2, y + 2, 20, 20, 5, 5);
                    g.setColor(Color.WHITE);
                    g.fillPolygon(new int[]{x + 9, x + 9, x + 17},
                            new int[]{y + 7, y + 17, y + 12}, 3);
                }
                case "pdf" -> {
                    g.fillRoundRect(x + 2, y + 2, 19, 19, 3, 3);
                    g.setColor(Color.WHITE);
                    g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 7));
                    g.drawString("PDF", x + 3, y + 14);
                }
                case "word", "excel", "ppt" -> {
                    g.fillRoundRect(x + 2, y + 2, 19, 19, 3, 3);
                    String text = kind.equals("word") ? "W" : kind.equals("excel") ? "X" : "P";
                    g.setColor(Color.WHITE);
                    g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));
                    g.drawString(text, x + 8, y + 16);
                }
                case "music" -> {
                    g.drawLine(x + 14, y + 3, x + 14, y + 16);
                    g.drawLine(x + 14, y + 3, x + 20, y + 5);
                    g.fillOval(x + 5, y + 14, 7, 5);
                    g.fillOval(x + 12, y + 15, 7, 5);
                }
                case "image" -> {
                    g.drawRoundRect(x + 2, y + 3, 19, 17, 3, 3);
                    g.fillOval(x + 6, y + 6, 3, 3);
                    g.drawLine(x + 4, y + 17, x + 10, y + 11);
                    g.drawLine(x + 10, y + 11, x + 14, y + 15);
                    g.drawLine(x + 14, y + 15, x + 18, y + 10);
                }
                case "organize" -> {
                    g.drawRect(x + 3, y + 4, 15, 4);
                    g.drawRect(x + 5, y + 9, 15, 4);
                    g.drawRect(x + 3, y + 14, 15, 4);
                }
                case "undo" -> {
                    g.drawArc(x + 4, y + 5, 16, 14, 35, 235);
                    g.drawLine(x + 4, y + 5, x + 4, y + 11);
                    g.drawLine(x + 4, y + 11, x + 10, y + 11);
                }
                case "history" -> {
                    g.drawArc(x + 5, y + 5, 14, 14, 35, 300);
                    g.drawLine(x + 5, y + 5, x + 5, y + 10);
                    g.drawLine(x + 5, y + 10, x + 10, y + 10);
                    g.drawLine(x + 12, y + 8, x + 12, y + 12);
                    g.drawLine(x + 12, y + 12, x + 15, y + 14);
                }
                case "folder" -> {
                    g.fillRoundRect(x + 1, y + 6, 20, 13, 3, 3);
                    g.fillRoundRect(x + 3, y + 3, 9, 5, 2, 2);
                }
                case "download" -> {
                    g.drawLine(x + 11, y + 2, x + 11, y + 14);
                    g.drawLine(x + 6, y + 10, x + 11, y + 15);
                    g.drawLine(x + 16, y + 10, x + 11, y + 15);
                    g.drawLine(x + 4, y + 19, x + 18, y + 19);
                }
                case "desktop" -> {
                    g.drawRoundRect(x + 2, y + 3, 19, 14, 2, 2);
                    g.drawLine(x + 8, y + 20, x + 14, y + 20);
                    g.drawLine(x + 11, y + 17, x + 11, y + 20);
                }
                case "software" -> {
                    g.drawRoundRect(x + 3, y + 3, 18, 18, 3, 3);
                    g.drawRoundRect(x + 8, y + 8, 8, 8, 2, 2);
                    for (int pin = 6; pin <= 18; pin += 6) {
                        g.drawLine(x + pin, y + 1, x + pin, y + 4);
                        g.drawLine(x + pin, y + 20, x + pin, y + 23);
                        g.drawLine(x + 1, y + pin, x + 4, y + pin);
                        g.drawLine(x + 20, y + pin, x + 23, y + pin);
                    }
                }
                case "document" -> {
                    g.drawRoundRect(x + 4, y + 2, 15, 20, 2, 2);
                    g.drawLine(x + 8, y + 8, x + 16, y + 8);
                    g.drawLine(x + 8, y + 12, x + 16, y + 12);
                    g.drawLine(x + 8, y + 16, x + 14, y + 16);
                }
                case "archive" -> {
                    g.drawRoundRect(x + 2, y + 5, 20, 16, 3, 3);
                    g.drawLine(x + 2, y + 9, x + 22, y + 9);
                    g.drawLine(x + 8, y + 5, x + 16, y + 5);
                    g.drawLine(x + 11, y + 11, x + 11, y + 17);
                    g.drawLine(x + 9, y + 15, x + 13, y + 15);
                }
                case "zip" -> {
                    g.fillRoundRect(x + 1, y + 3, 22, 19, 3, 3);
                    g.setColor(new Color(85, 85, 85));
                    for (int zipper = 4; zipper < 15; zipper += 4) {
                        g.drawLine(x + 11, y + zipper, x + 11, y + zipper + 2);
                    }
                    g.drawRect(x + 9, y + 16, 4, 4);
                }
                case "trash" -> {
                    g.drawRoundRect(x + 5, y + 6, 12, 14, 2, 2);
                    g.drawLine(x + 3, y + 5, x + 19, y + 5);
                    g.drawLine(x + 8, y + 2, x + 14, y + 2);
                }
                case "search" -> {
                    g.drawOval(x + 3, y + 3, 12, 12);
                    g.drawLine(x + 14, y + 14, x + 20, y + 20);
                }
                case "move", "back" -> {
                    g.drawLine(x + 3, y + 11, x + 20, y + 11);
                    g.drawLine(x + 3, y + 11, x + 9, y + 5);
                    g.drawLine(x + 3, y + 11, x + 9, y + 17);
                }
                case "forward" -> {
                    g.drawLine(x + 3, y + 11, x + 20, y + 11);
                    g.drawLine(x + 20, y + 11, x + 14, y + 5);
                    g.drawLine(x + 20, y + 11, x + 14, y + 17);
                }
                case "up" -> {
                    g.drawLine(x + 11, y + 20, x + 11, y + 3);
                    g.drawLine(x + 11, y + 3, x + 5, y + 9);
                    g.drawLine(x + 11, y + 3, x + 17, y + 9);
                }
                case "refresh" -> {
                    g.drawArc(x + 3, y + 3, 16, 16, 45, 275);
                    g.drawLine(x + 17, y + 4, x + 20, y + 4);
                    g.drawLine(x + 20, y + 4, x + 20, y + 8);
                }
                case "list" -> {
                    g.fillRect(x + 3, y + 4, 3, 3);
                    g.fillRect(x + 3, y + 10, 3, 3);
                    g.fillRect(x + 3, y + 16, 3, 3);
                    g.drawLine(x + 9, y + 5, x + 20, y + 5);
                    g.drawLine(x + 9, y + 11, x + 20, y + 11);
                    g.drawLine(x + 9, y + 17, x + 20, y + 17);
                }
                case "grid" -> {
                    g.drawRect(x + 3, y + 3, 6, 6);
                    g.drawRect(x + 14, y + 3, 6, 6);
                    g.drawRect(x + 3, y + 14, 6, 6);
                    g.drawRect(x + 14, y + 14, 6, 6);
                }
                case "details" -> {
                    g.drawRect(x + 3, y + 3, 17, 17);
                    g.drawLine(x + 7, y + 8, x + 17, y + 8);
                    g.drawLine(x + 7, y + 13, x + 17, y + 13);
                    g.drawLine(x + 7, y + 18, x + 14, y + 18);
                }
                case "copy" -> {
                    g.drawRect(x + 7, y + 3, 12, 15);
                    g.drawRect(x + 3, y + 7, 12, 15);
                }
                case "min" -> g.drawLine(x + 5, y + 12, x + 19, y + 12);
                case "max" -> g.drawRect(x + 5, y + 5, 14, 14);
                case "close" -> {
                    g.drawLine(x + 5, y + 5, x + 19, y + 19);
                    g.drawLine(x + 19, y + 5, x + 5, y + 19);
                }
                case "check" -> {
                    g.setStroke(new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g.drawLine(x + 4, y + 12, x + 9, y + 17);
                    g.drawLine(x + 9, y + 17, x + 20, y + 6);
                }
                case "stop" -> g.fillRect(x + 5, y + 5, 13, 13);
                default -> g.drawOval(x + 3, y + 3, 16, 16);
            }
            g.dispose();
        }

        @Override
        public int getIconWidth() {
            return iconSize;
        }

        @Override
        public int getIconHeight() {
            return iconSize;
        }
    }

    private void styleButton(JButton button, Color background) {
        button.setBackground(background);
        button.setForeground(Color.WHITE);
        button.setFocusPainted(false);
        button.setBorder(BorderFactory.createEmptyBorder(7, 12, 7, 12));
        button.setFont(button.getFont().deriveFont(Font.BOLD));
    }

    private JComponent sectionLabel(String text) {
        JPanel row = new JPanel(new BorderLayout(0, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.setPreferredSize(new Dimension(325, 36));
        row.setMinimumSize(new Dimension(325, 36));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));

        JLabel label = new JLabel(text);
        label.setForeground(TEXT_MUTED);
        label.setFont(uiFont(Font.BOLD, 18f));
        label.setBorder(new EmptyBorder(0, 0, 5, 0));
        row.add(label, BorderLayout.NORTH);

        JSeparator line = new JSeparator(SwingConstants.HORIZONTAL);
        line.setForeground(new Color(0x59, 0x61, 0x70));
        line.setBackground(new Color(0x59, 0x61, 0x70));
        line.setPreferredSize(new Dimension(0, 1));
        row.add(line, BorderLayout.SOUTH);
        return row;
    }

    private JComponent separator() {
        JSeparator separator = new JSeparator();
        separator.setForeground(BORDER_COLOR);
        separator.setMaximumSize(new Dimension(Integer.MAX_VALUE, 1));
        return separator;
    }

    private static class SidebarButton extends JButton {
        private boolean hovered;

        private SidebarButton(String text) {
            super(text);
            setOpaque(false);
            setContentAreaFilled(false);
            setBorderPainted(false);
        }

        private void setHovered(boolean hovered) {
            this.hovered = hovered;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (hovered) {
                g.setColor(SIDEBAR_HOVER_GREEN);
                g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 8, 8);
            }
            g.dispose();
            super.paintComponent(graphics);
        }
    }

    private static class ToolbarButton extends JButton {
        private boolean hovered;

        private ToolbarButton(String text) {
            super(text);
            setOpaque(false);
            setContentAreaFilled(false);
        }

        private void setHovered(boolean hovered) {
            this.hovered = hovered;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(hovered ? SIDEBAR_HOVER_GREEN : getBackground());
            g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 7, 7);
            g.dispose();
            super.paintComponent(graphics);
        }
    }

    private JButton menuButton(String text, boolean selected) {
        return menuButton(text, selected, null);
    }

    private JButton menuButton(String text, boolean selected, Icon icon) {
        SidebarButton button = new SidebarButton(text);
        button.setHorizontalAlignment(SwingConstants.LEFT);
        button.setIcon(icon);
        button.setIconTextGap(10);
        button.setForeground(TEXT_DARK);
        button.setBackground(SELECTED_GREEN);
        button.setOpaque(false);
        button.setContentAreaFilled(false);
        button.setBorderPainted(false);
        button.setFocusPainted(false);
        button.setBorder(new EmptyBorder(12, 26, 12, 12));
        button.setFont(uiFont(Font.PLAIN, 16f));
        button.setAlignmentX(Component.CENTER_ALIGNMENT);
        button.setPreferredSize(new Dimension(319, 36));
        button.setMaximumSize(new Dimension(319, 36));
        button.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent event) {
                button.setHovered(true);
            }

            @Override
            public void mouseExited(MouseEvent event) {
                button.setHovered(false);
            }
        });
        return button;
    }

    private JButton primaryButton(String text) {
        return primaryButton(text, null);
    }

    private JButton primaryButton(String text, Icon icon) {
        JButton button = new JButton(text);
        button.setIcon(icon);
        button.setIconTextGap(8);
        button.setForeground(Color.WHITE);
        button.setBackground(PRIMARY_GREEN);
        button.setFocusPainted(false);
        button.setBorder(new EmptyBorder(12, 14, 12, 14));
        button.setFont(uiFont(Font.BOLD, 18f));
        button.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        return button;
    }

    private JButton secondaryButton(String text) {
        return secondaryButton(text, null);
    }

    private JButton secondaryButton(String text, Icon icon) {
        ToolbarButton button = new ToolbarButton(text);
        button.setIcon(icon);
        button.setIconTextGap(8);
        button.setForeground(TEXT_DARK);
        button.setBackground(CARD_BACKGROUND);
        button.setFocusPainted(false);
        button.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER_COLOR),
                new EmptyBorder(10, 12, 10, 12)));
        button.setFont(uiFont(Font.BOLD, 18f));
        button.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        return button;
    }

    private JButton linkButton(String text) {
        return linkButton(text, null);
    }

    private JButton linkButton(String text, Icon icon) {
        SidebarButton button = new SidebarButton(text);
        button.setHorizontalAlignment(SwingConstants.LEFT);
        button.setIcon(icon);
        button.setIconTextGap(10);
        button.setForeground(TEXT_DARK);
        button.setBackground(new Color(0, 0, 0, 0));
        button.setOpaque(false);
        button.setContentAreaFilled(false);
        button.setBorderPainted(false);
        button.setFocusPainted(false);
        button.setBorder(new EmptyBorder(10, 24, 10, 10));
        button.setFont(uiFont(Font.PLAIN, 16f));
        button.setAlignmentX(Component.CENTER_ALIGNMENT);
        button.setPreferredSize(new Dimension(285, 38));
        button.setMaximumSize(new Dimension(285, 38));
        button.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent event) {
                button.setHovered(true);
            }

            @Override
            public void mouseExited(MouseEvent event) {
                button.setHovered(false);
            }
        });
        return button;
    }

    private JButton iconButton(String text) {
        return iconButton(text, null);
    }

    private JButton iconButton(String text, Icon icon) {
        ToolbarButton button = new ToolbarButton(text);
        button.setIcon(icon);
        button.setIconTextGap(8);
        button.setForeground(TEXT_DARK);
        button.setBackground(CARD_BACKGROUND);
        button.setFocusPainted(false);
        button.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER_COLOR),
                new EmptyBorder(7, 10, 7, 10)));
        button.setFont(uiFont(Font.PLAIN, 18f));
        return button;
    }

    private void compactToolbarButton(JButton button) {
        button.setFont(uiFont(Font.PLAIN, 14f));
        button.setMargin(new Insets(4, 8, 4, 8));
        button.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER_COLOR),
                new EmptyBorder(4, 8, 4, 8)));
        button.setOpaque(false);
        button.setContentAreaFilled(false);
        if (button instanceof ToolbarButton toolbarButton) {
            toolbarButton.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent event) {
                    toolbarButton.setHovered(true);
            }

            @Override
            public void mouseExited(MouseEvent event) {
                    toolbarButton.setHovered(false);
            }
            });
        }
    }

    private void styleTextField(JTextField field) {
        field.setBackground(CARD_BACKGROUND);
        field.setForeground(TEXT_DARK);
        field.setCaretColor(TEXT_DARK);
        field.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER_COLOR),
                new EmptyBorder(10, 12, 10, 12)));
        field.setFont(uiFont(Font.PLAIN, 18f));
    }

    private void selectOperation(String title, String description, String command) {
        setOperationDetails(title, description);
        runBuiltIn(command);
    }

    private void setOperationDetails(String title, String description) {
        detailTitleLabel.setText(title);
        detailTextArea.setText(description);
    }

    private void runCommand(ActionEvent event) {
        String commandLine = commandField.getText().trim();
        if (commandLine.isEmpty()) {
            return;
        }

        append("$ " + commandLine);
        commandField.setText("");
        Path operationFolder = currentDir;
        String operationStatus = "Completed";

        try {
            List<String> parts = splitCommand(commandLine);
            String command = parts.getFirst().toLowerCase(Locale.ROOT);
            List<String> args = parts.subList(1, parts.size());

            switch (command) {
                case "pwd" -> append(currentDir.toString());
                case "ls" -> listDirectory(args);
                case "cd" -> changeDirectory(args);
                case "mkdir" -> makeDirectory(args);
                case "touch" -> touchFile(args);
                case "cp" -> copyPath(args);
                case "mv" -> movePath(args);
                case "rm" -> removePath(args);
                case "cat" -> showFile(args);
                case "find" -> findFiles(args);
                case "sort-camera-photos" -> sortCameraPhotos();
                case "sort-camera-videos" -> sortCameraVideos();
                case "sort-pdfs" -> sortFilesByType("sort-pdfs", "My_pdf", "pdf");
                case "sort-music" -> sortFilesByType("sort-music", "My_audio", "mp3", "wav", "flac", "m4a", "aac", "ogg", "wma");
                case "sort-videos" -> sortFilesByType("sort-videos", "My_video", "mp4", "mov", "avi", "wmv", "mkv", "flv", "mpeg", "mpg", "3gp", "webm");
                case "sort-images" -> sortFilesByType("sort-images", "All_Photo", "jpg", "jpeg", "png", "gif", "bmp");
                case "sort-all" -> sortAllTypes();
                case "final-sort" -> finalSort();
                case "sort-date" -> sortPhotosByDate(args);
                case "undo-last-sort" -> undoLastSort();
                case "delete-empty-folders" -> deleteEmptyFolders();
                case "search-name" -> searchByName(args, false);
                case "search-iname" -> searchByName(args, true);
                case "search-ext" -> searchByExtension(args);
                case "copy-name" -> copyNameMatches(args);
                case "clear" -> outputArea.setText("");
                case "help" -> printHelp();
                default -> append("Unknown command. Type help to see supported commands.");
            }
        } catch (Exception ex) {
            append("Error: " + ex.getMessage());
            operationStatus = "Failed: " + ex.getMessage();
        }

        recordActivity(commandLine, operationFolder, operationStatus, "Command execution");

        refreshFiles();
    }

    private void listDirectory(List<String> args) throws IOException {
        Path dir = args.isEmpty() ? currentDir : resolve(args.getFirst());
        if (!Files.isDirectory(dir)) {
            throw new IOException("Not a directory: " + dir);
        }

        try (Stream<Path> paths = Files.list(dir)) {
            paths.sorted(pathComparator()).forEach(path -> {
                try {
                    append(formatPath(path));
                } catch (IOException ex) {
                    append(path.getFileName() + "  [cannot read]");
                }
            });
        }
    }

    private void changeDirectory(List<String> args) throws IOException {
        if (args.isEmpty()) {
            currentDir = Paths.get(System.getProperty("user.home")).toAbsolutePath().normalize();
            return;
        }

        Path target = resolve(args.getFirst());
        if (!Files.isDirectory(target)) {
            throw new IOException("Directory not found: " + target);
        }
        currentDir = target;
    }

    private void makeDirectory(List<String> args) throws IOException {
        requireArgs(args, 1, "mkdir <directory>");
        Files.createDirectories(resolve(args.getFirst()));
        append("Directory created.");
    }

    private void touchFile(List<String> args) throws IOException {
        requireArgs(args, 1, "touch <file>");
        Path file = resolve(args.getFirst());
        if (file.getParent() != null) {
            Files.createDirectories(file.getParent());
        }
        if (Files.exists(file)) {
            Files.setLastModifiedTime(file, java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis()));
            append("Timestamp updated.");
        } else {
            Files.createFile(file);
            append("File created.");
        }
    }

    private void copyPath(List<String> args) throws IOException {
        requireArgs(args, 2, "cp <source> <destination>");
        Path source = resolve(args.get(0));
        Path destination = resolve(args.get(1));
        if (!Files.exists(source)) {
            throw new IOException("Source not found: " + source);
        }

        if (Files.isDirectory(source)) {
            copyDirectory(source, destination);
        } else {
            if (Files.isDirectory(destination)) {
                destination = destination.resolve(source.getFileName());
            }
            if (destination.getParent() != null) {
                Files.createDirectories(destination.getParent());
            }
            Files.copy(source, destination, StandardCopyOption.REPLACE_EXISTING);
        }
        append("Copied.");
    }

    private void movePath(List<String> args) throws IOException {
        requireArgs(args, 2, "mv <source> <destination>");
        Path source = resolve(args.get(0));
        Path destination = resolve(args.get(1));
        if (Files.isDirectory(destination)) {
            destination = destination.resolve(source.getFileName());
        }
        if (destination.getParent() != null) {
            Files.createDirectories(destination.getParent());
        }
        Files.move(source, destination, StandardCopyOption.REPLACE_EXISTING);
        append("Moved.");
    }

    private void removePath(List<String> args) throws IOException {
        requireArgs(args, 1, "rm <file-or-directory>");
        Path target = resolve(args.getFirst());
        if (!Files.exists(target)) {
            throw new IOException("Path not found: " + target);
        }

        int answer = JOptionPane.showConfirmDialog(this,
                "Delete this path?\n" + target,
                "Confirm delete",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE);
        if (answer != JOptionPane.YES_OPTION) {
            append("Delete cancelled.");
            return;
        }

        if (Files.isDirectory(target)) {
            try (Stream<Path> walk = Files.walk(target)) {
                walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                    try {
                        Files.delete(path);
                    } catch (IOException ex) {
                        throw new RuntimeException(ex);
                    }
                });
            } catch (RuntimeException ex) {
                if (ex.getCause() instanceof IOException io) {
                    throw io;
                }
                throw ex;
            }
        } else {
            Files.delete(target);
        }
        append("Deleted.");
    }

    private void showFile(List<String> args) throws IOException {
        requireArgs(args, 1, "cat <file>");
        Path file = resolve(args.getFirst());
        if (!Files.isRegularFile(file)) {
            throw new IOException("Not a file: " + file);
        }
        long size = Files.size(file);
        if (size > 200_000) {
            throw new IOException("File is too large to preview safely in the app.");
        }
        append(Files.readString(file, StandardCharsets.UTF_8));
    }

    private void findFiles(List<String> args) throws IOException {
        requireArgs(args, 1, "find <name-text>");
        String needle = args.getFirst().toLowerCase(Locale.ROOT);
        collectReadablePaths(currentDir, 8, false).stream()
                .filter(path -> path.getFileName() != null)
                .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).contains(needle))
                .sorted(pathComparator())
                .limit(200)
                .forEach(path -> append(currentDir.relativize(path).toString()));
    }

    private void sortCameraPhotos() throws IOException {
        List<MoveRecord> plan = buildMovePlan(findMatchingFiles("IMG*.jpg", "IMG*.jpeg", "DSC*.jpeg", "DSC*.jpg"), "CAMERA_PHOTO", new HashSet<>(), new HashSet<>());
        runMovePlanWithPreview("sort-camera-photos", plan);
    }

    private void sortCameraVideos() throws IOException {
        List<MoveRecord> plan = buildMovePlan(findMatchingFiles("VID*.MPEG-4", "VID*.mp4"), "CAMERA_VEDIOS", new HashSet<>(), new HashSet<>());
        runMovePlanWithPreview("sort-camera-videos", plan);
    }

    private void sortAllTypes() throws IOException {
        runMovePlanWithPreview("sort-all", buildSortAllPlan(new HashSet<>(), new HashSet<>()));
    }

    private void sortFilesByType(String label, String folderName, String... extensions) throws IOException {
        List<MoveRecord> plan = buildMovePlan(findSortableByExtensions(extensions), folderName, new HashSet<>(), new HashSet<>());
        runMovePlanWithPreview(label, plan);
    }

    private void finalSort() throws IOException {
        Set<Path> usedSources = new HashSet<>();
        Set<Path> reservedDestinations = new HashSet<>();
        List<MoveRecord> plan = new ArrayList<>();
        plan.addAll(buildMovePlan(findMatchingFiles("IMG*.jpg", "IMG*.jpeg", "DSC*.jpeg", "DSC*.jpg"), "CAMERA_PHOTO", usedSources, reservedDestinations));
        plan.addAll(buildMovePlan(findMatchingFiles("VID*.MPEG-4", "VID*.mp4"), "CAMERA_VEDIOS", usedSources, reservedDestinations));
        plan.addAll(buildSortAllPlan(usedSources, reservedDestinations));
        runMovePlanWithPreview("final-sort", plan);
    }

    private void sortPhotosByDate(List<String> args) throws IOException {
        requireArgs(args, 1, "sort-date <yyyymmdd> [folder-name]");
        String date = args.getFirst();
        String folder = args.size() >= 2 ? args.get(1) : "kolkata_PHOTO";
        List<MoveRecord> plan = buildMovePlan(findMatchingFiles("IMG_" + date + "*.jpg", "IMG_" + date + "*.jpeg"), folder, new HashSet<>(), new HashSet<>());
        runMovePlanWithPreview("sort-date " + date, plan);
    }

    private void deleteEmptyFolders() throws IOException {
        List<Path> directories = collectReadablePaths(currentDir, Integer.MAX_VALUE, false).stream()
                .filter(Files::isDirectory)
                .filter(path -> !path.equals(currentDir))
                .sorted(Comparator.reverseOrder())
                .toList();

        List<Path> emptyDirectories = new ArrayList<>();
        for (Path directory : directories) {
            try (Stream<Path> children = Files.list(directory)) {
                if (children.findAny().isEmpty()) {
                    emptyDirectories.add(directory);
                }
            } catch (IOException ex) {
                append("Skipped locked/unreadable folder: " + directory + " (" + ex.getMessage() + ")");
            }
        }

        if (emptyDirectories.isEmpty()) {
            append("No empty folders found under " + currentDir + ".");
            return;
        }

        StringBuilder folderDetails = new StringBuilder();
        folderDetails.append("Root folder:\n").append(currentDir)
                .append("\n\nEmpty folders to delete (").append(emptyDirectories.size()).append("):\n");
        emptyDirectories.forEach(directory -> folderDetails.append("- ").append(directory).append('\n'));
        folderDetails.append("\nThis action cannot be undone.");
        JTextArea folderDetailsArea = new JTextArea(folderDetails.toString());
        folderDetailsArea.setEditable(false);
        folderDetailsArea.setLineWrap(false);
        folderDetailsArea.setFont(uiFont(Font.PLAIN, 13f));
        JScrollPane folderDetailsScroll = new JScrollPane(folderDetailsArea);
        folderDetailsScroll.setPreferredSize(new Dimension(760, 320));
        int answer = JOptionPane.showConfirmDialog(this,
                folderDetailsScroll,
                "Confirm permanent delete",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE);
        if (answer != JOptionPane.YES_OPTION) {
            append("Delete empty folders cancelled.");
            return;
        }

        int deleted = 0;
        int skipped = 0;
        for (Path directory : emptyDirectories) {
            try {
                Files.delete(directory);
                deleted++;
            } catch (IOException ex) {
                append("Skipped locked folder: " + directory + " (" + ex.getMessage() + ")");
                skipped++;
            }
        }
        append("Empty folders deleted: " + deleted + ", skipped: " + skipped);
        statusLabel.setText(deleted + " empty folders deleted");
        showOperationCompletedDialog("Empty folders deleted", deleted, skipped,
                "Folders removed from:\n" + currentDir);
    }

    private void searchByName(List<String> args, boolean ignoreCase) throws IOException {
        requireArgs(args, 1, ignoreCase ? "search-iname <pattern>" : "search-name <pattern>");
        String pattern = args.getFirst();
        List<Path> matches = findMatching(pattern, ignoreCase, false);
        printMatches(matches);
    }

    private void searchCompressedFiles() throws IOException {
        currentSearchMatches = findByExtensions(false, "zip", "rar");
        setContextualActionsVisible(!currentSearchMatches.isEmpty());
        showPathsInFileTable(currentSearchMatches);
        setOperationDetails("Archive Files",
                "Found " + currentSearchMatches.size() + " ZIP or RAR archive(s) under:\n" + currentDir);
        append("Archive files found: " + currentSearchMatches.size());
        statusLabel.setText(currentSearchMatches.size() + " archive files found");
    }

    private void runCategoryPatternSearch(String title, String description, String... patterns) {
        try {
            showCategoryResults(title, description, findMatchingFiles(patterns));
        } catch (IOException ex) {
            append(title + " search error: " + ex.getMessage());
        }
    }

    private void runCategoryExtensionSearch(String title, String description, String... extensions) {
        try {
            Set<Path> matches = new HashSet<>();
            for (String extension : extensions) {
                matches.addAll(findSortableByExtensions(extension));
            }
            showCategoryResults(title, description, matches.stream().sorted(pathComparator()).toList());
        } catch (IOException ex) {
            append(title + " search error: " + ex.getMessage());
        }
    }

    private void runAllCategorySearch() {
        try {
            List<Path> matches = collectReadablePaths(currentDir, Integer.MAX_VALUE, false).stream()
                    .filter(Files::isRegularFile)
                    .sorted(pathComparator())
                    .toList();
            showCategoryResults("Organize All Files",
                    "Finds all readable files under the selected folder and its subfolders.", matches);
            organizeAllResultsActive = true;
        } catch (IOException ex) {
            append("Organize All Files search error: " + ex.getMessage());
        }
    }

    private void showCategoryResults(String title, String description, List<Path> matches) {
        organizeAllResultsActive = false;
        currentSearchMatches = new ArrayList<>(matches);
        setContextualActionsVisible(!currentSearchMatches.isEmpty());
        showPathsInFileTable(currentSearchMatches);
        setOperationDetails(title, description + "\n\nFound: " + currentSearchMatches.size() + " file(s).");
        append(title + " found: " + currentSearchMatches.size());
        statusLabel.setText(currentSearchMatches.size() + " files found");
    }

    private void findDuplicateFiles() {
        if (activeTransfer != null) {
            append("Finish the current file transfer before searching for duplicates.");
            return;
        }
        progressBar.setIndeterminate(true);
        progressBar.setString("Scanning for duplicates...");
        statusLabel.setText("Scanning for duplicates...");
        SwingWorker<List<DuplicateGroup>, Integer> worker = new SwingWorker<>() {
            @Override
            protected List<DuplicateGroup> doInBackground() throws Exception {
                Map<Long, List<Path>> sameSize = new LinkedHashMap<>();
                List<Path> files = collectReadablePaths(currentDir, Integer.MAX_VALUE, false).stream()
                        .filter(Files::isRegularFile)
                        .toList();
                for (Path file : files) {
                    try {
                        sameSize.computeIfAbsent(Files.size(file), ignored -> new ArrayList<>()).add(file);
                    } catch (IOException ignored) {
                        // The file may disappear or be locked while scanning.
                    }
                }

                List<DuplicateGroup> results = new ArrayList<>();
                int hashed = 0;
                for (List<Path> candidates : sameSize.values()) {
                    if (isCancelled()) break;
                    if (candidates.size() < 2) continue;
                    Map<String, List<Path>> sameHash = new LinkedHashMap<>();
                    for (Path file : candidates) {
                        try {
                            sameHash.computeIfAbsent(fileHash(file), ignored -> new ArrayList<>()).add(file);
                        } catch (IOException ignored) {
                            // Skip files that cannot be read.
                        }
                        publish(++hashed);
                    }
                    for (Map.Entry<String, List<Path>> entry : sameHash.entrySet()) {
                        if (entry.getValue().size() > 1) {
                            results.add(new DuplicateGroup(
                                    Files.size(entry.getValue().getFirst()), entry.getKey(),
                                    entry.getValue().stream().sorted(pathComparator()).toList()));
                        }
                    }
                }
                return results.stream()
                        .sorted(Comparator.comparingLong(DuplicateGroup::size)
                                .thenComparing(group -> group.files().getFirst().toString()))
                        .toList();
            }

            @Override
            protected void done() {
                progressBar.setIndeterminate(false);
                try {
                    duplicateGroups = get();
                    List<Path> duplicates = duplicateGroups.stream()
                            .flatMap(group -> group.files().stream())
                            .toList();
                    currentSearchMatches = new ArrayList<>(duplicates);
                    organizeAllResultsActive = false;
                    setContextualActionsVisible(false);
                    showPathsInFileTable(currentSearchMatches);
                    updateFileSummary();
                    statusLabel.setText(duplicates.size() + " duplicate files found");
                    setOperationDetails("Duplicate Files",
                            duplicateGroups.size() + " duplicate group(s) found.\n\n"
                                    + duplicates.size() + " file(s) share content with another file.\n"
                                    + "Open Duplicate Files actions to keep, delete, or move duplicates.");
                    append("Duplicate scan complete: " + duplicateGroups.size()
                            + " group(s), " + duplicates.size() + " file(s).");
                    showDuplicateManager();
                } catch (Exception ex) {
                    statusLabel.setText("Duplicate scan failed");
                    append("Duplicate scan error: " + ex.getMessage());
                } finally {
                    progressBar.setString("Ready");
                }
            }
        };
        worker.execute();
    }

    private String fileHash(Path file) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[64 * 1024];
            try (var input = Files.newInputStream(file)) {
                int read;
                while ((read = input.read(buffer)) != -1) {
                    digest.update(buffer, 0, read);
                }
            }
            StringBuilder hex = new StringBuilder();
            for (byte value : digest.digest()) {
                hex.append(String.format(Locale.ROOT, "%02x", value));
            }
            return hex.toString();
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IOException("SHA-256 is unavailable", ex);
        }
    }

    private void showDuplicateManager() {
        if (duplicateGroups.isEmpty()) {
            JOptionPane.showMessageDialog(this,
                    "No duplicate files were found under:\n" + currentDir,
                    "Duplicate Files", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        DefaultTableModel model = new ReadOnlyTableModel("Group", "File name", "Location", "Size");
        for (int groupIndex = 0; groupIndex < duplicateGroups.size(); groupIndex++) {
            DuplicateGroup group = duplicateGroups.get(groupIndex);
            for (Path file : group.files()) {
                model.addRow(new Object[]{
                        "Duplicate " + (groupIndex + 1),
                        file.getFileName().toString(),
                        displayTransferPath(file.getParent() == null ? file : file.getParent()),
                        humanSize(group.size())
                });
            }
        }
        JTable table = new JTable(model);
        table.setAutoCreateRowSorter(true);
        JScrollPane scroll = new JScrollPane(table);
        scroll.setPreferredSize(new Dimension(920, 330));
        JLabel summary = new JLabel(duplicateGroups.size() + " duplicate group(s) found. Choose how to handle extra copies:");
        summary.setForeground(TEXT_DARK);

        JDialog dialog = new JDialog(this, "Duplicate Files", true);
        JPanel root = new JPanel(new BorderLayout(0, 10));
        root.setBackground(APP_BACKGROUND);
        root.setBorder(new EmptyBorder(14, 14, 14, 14));
        root.add(summary, BorderLayout.NORTH);
        root.add(scroll, BorderLayout.CENTER);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 7, 0));
        actions.setOpaque(false);
        JButton oldest = new JButton("Keep oldest");
        JButton newest = new JButton("Keep newest");
        JButton one = new JButton("Keep one");
        JButton move = new JButton("Move duplicates");
        JButton close = new JButton("Close");
        for (JButton button : List.of(oldest, newest, one, move, close)) {
            button.setFocusPainted(false);
            button.setFont(uiFont(Font.PLAIN, 12f));
        }
        oldest.addActionListener(e -> { dialog.dispose(); deleteDuplicateSelection("oldest"); });
        newest.addActionListener(e -> { dialog.dispose(); deleteDuplicateSelection("newest"); });
        one.addActionListener(e -> { dialog.dispose(); deleteDuplicateSelection("one"); });
        move.addActionListener(e -> { dialog.dispose(); moveDuplicatesToReview(); });
        close.addActionListener(e -> dialog.dispose());
        actions.add(oldest);
        actions.add(newest);
        actions.add(one);
        actions.add(move);
        actions.add(close);
        root.add(actions, BorderLayout.SOUTH);
        dialog.setContentPane(root);
        dialog.setSize(980, 500);
        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);
    }

    private List<Path> duplicateVictims(String keepMode) {
        List<Path> victims = new ArrayList<>();
        for (DuplicateGroup group : duplicateGroups) {
            List<Path> files = group.files();
            Path keeper = switch (keepMode) {
                case "oldest" -> files.stream().min(Comparator.comparing(this::lastModifiedSafely)).orElse(files.getFirst());
                case "newest" -> files.stream().max(Comparator.comparing(this::lastModifiedSafely)).orElse(files.getFirst());
                default -> files.stream().sorted(pathComparator()).findFirst().orElse(files.getFirst());
            };
            files.stream().filter(file -> !file.equals(keeper)).forEach(victims::add);
        }
        return victims;
    }

    private long lastModifiedSafely(Path path) {
        try {
            return Files.getLastModifiedTime(path).toMillis();
        } catch (IOException ex) {
            return Long.MAX_VALUE;
        }
    }

    private void deleteDuplicateSelection(String keepMode) {
        List<Path> victims = duplicateVictims(keepMode);
        if (victims.isEmpty()) return;
        int answer = JOptionPane.showConfirmDialog(this,
                "Move " + victims.size() + " duplicate file(s) to the Windows Recycle Bin?\n"
                        + "The kept copy will remain in each group.\n"
                        + "You can restore them from the Windows Recycle Bin.",
                "Confirm duplicate removal", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (answer != JOptionPane.YES_OPTION) return;
        progressBar.setIndeterminate(true);
        progressBar.setString("Sending duplicates to Recycle Bin...");
        statusLabel.setText("Sending duplicates to Recycle Bin...");
        SwingWorker<RecycleResult, Void> worker = new SwingWorker<>() {
            @Override
            protected RecycleResult doInBackground() {
                return sendFilesToRecycleBin(victims);
            }

            @Override
            protected void done() {
                progressBar.setIndeterminate(false);
                try {
                    RecycleResult result = get();
                    List<Path> removedVictims = victims.stream()
                            .filter(path -> !Files.exists(path))
                            .toList();
                    int sentCount = Math.max(result.sent(), removedVictims.size());
                    int failedCount = victims.size() - removedVictims.size();
                    List<Path> failedVictims = victims.stream()
                            .filter(Files::exists)
                            .toList();
                    recordActivity("Remove duplicate files", currentDir,
                            failedCount == 0 ? "Completed" : "Partial",
                            "Sent to Windows Recycle Bin: " + sentCount
                                    + "; failed: " + failedCount + "; kept " + keepMode);
                    currentSearchMatches.removeAll(removedVictims);
                    refreshVisibleResults();
                    if (!failedVictims.isEmpty()) {
                        append(failedVictims.size()
                                + " duplicate(s) were not accepted by Windows; moving them to Duplicate_Review.");
                        moveDuplicateFallback(failedVictims);
                        return;
                    }
                    if (sentCount > 0) {
                        statusLabel.setText(sentCount + " duplicates sent to Recycle Bin; file explorer refreshed");
                        append("Duplicate removal complete: sent=" + sentCount
                                + ", failed=" + failedCount);
                        progressBar.setValue(victims.size());
                        progressBar.setMaximum(victims.size());
                        progressBar.setString("Complete: " + sentCount + " / " + victims.size());
                        showOperationCompletedDialog("Duplicates moved to Recycle Bin",
                                sentCount, failedCount,
                                "Kept " + keepMode + " copy in each duplicate group.\n"
                                        + "Restore removed files from the Windows Recycle Bin.");
                    } else {
                        statusLabel.setText("Duplicates were not moved to Recycle Bin");
                        progressBar.setString("Failed: 0 / " + victims.size());
                        showOperationCompletedDialog("Duplicate removal failed", 0, victims.size(),
                                "Windows did not remove the duplicate files from their original locations.");
                    }
                } catch (Exception ex) {
                    progressBar.setString("Failed");
                    statusLabel.setText("Recycle Bin operation failed");
                    append("Recycle Bin error: " + ex.getMessage());
                }
            }
        };
        worker.execute();
    }

    private void moveDuplicateFallback(List<Path> failedVictims) {
        Path reviewFolder = currentDir.resolve("Duplicate_Review").toAbsolutePath().normalize();
        try {
            List<MoveRecord> plan = buildMovePlan(failedVictims, reviewFolder,
                    new HashSet<>(), new HashSet<>());
            if (plan.isEmpty()) {
                statusLabel.setText("Duplicate fallback failed");
                showOperationCompletedDialog("Duplicate removal failed", 0, failedVictims.size(),
                        "Windows rejected the Recycle Bin operation and the review-folder fallback could not run.");
                return;
            }
            recordActivity("Move duplicate fallback", currentDir, "Started",
                    "Review folder: " + reviewFolder + "; files: " + plan.size());
            executeMovePlan("duplicate-fallback", plan);
        } catch (IOException ex) {
            append("Duplicate fallback error: " + ex.getMessage());
            showOperationCompletedDialog("Duplicate removal failed", 0, failedVictims.size(),
                    "Could not move failed duplicates to Duplicate_Review.");
        }
    }

    private RecycleResult sendFilesToRecycleBin(List<Path> files) {
        if (!System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win")) {
            return new RecycleResult(0, files.size());
        }
        sendFilesToRecycleBinNative(files);
        List<Path> remaining = files.stream().filter(Files::exists).toList();
        if (remaining.isEmpty()) {
            return new RecycleResult(files.size(), 0);
        }
        int alreadySent = files.size() - remaining.size();
        StringBuilder script = new StringBuilder()
                .append("Add-Type -AssemblyName Microsoft.VisualBasic; ")
                .append("$paths=@(");
        for (int i = 0; i < remaining.size(); i++) {
            if (i > 0) script.append(',');
            script.append('\'').append(remaining.get(i).toAbsolutePath().normalize()
                    .toString().replace("'", "''")).append('\'');
        }
        script.append("); $ok=0; $failed=0; foreach($p in $paths){ try { ")
                .append("[Microsoft.VisualBasic.FileIO.FileSystem]::DeleteFile($p, ")
                .append("[Microsoft.VisualBasic.FileIO.UIOption]::OnlyErrorDialogs, ")
                .append("[Microsoft.VisualBasic.FileIO.RecycleOption]::SendToRecycleBin); $ok++ ")
                .append("} catch { $failed++ } }; Write-Output ($ok.ToString() + ',' + $failed.ToString())");
        String encoded = Base64.getEncoder().encodeToString(
                script.toString().getBytes(StandardCharsets.UTF_16LE));
        try {
            Process process = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive",
                    "-EncodedCommand", encoded)
                    .redirectErrorStream(true).start();
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            process.waitFor();
            String[] counts = output.split(",");
            if (counts.length == 2) {
                return new RecycleResult(alreadySent + parseInt(counts[0]), parseInt(counts[1]));
            }
        } catch (Exception ex) {
            append("Could not access Windows Recycle Bin: " + ex.getMessage());
        }
        RecycleResult shellResult = sendFilesToRecycleBinWithShell(remaining);
        return new RecycleResult(alreadySent + shellResult.sent(), shellResult.failed());
    }

    private RecycleResult sendFilesToRecycleBinNative(List<Path> files) {
        StringBuilder script = new StringBuilder()
                .append("Add-Type @'\n")
                .append("using System; using System.Runtime.InteropServices;\n")
                .append("public static class OneClickRecycle {\n")
                .append("[StructLayout(LayoutKind.Sequential, CharSet=CharSet.Unicode)]\n")
                .append("public struct Op { public IntPtr hwnd; public uint wFunc; public string pFrom; public string pTo; public ushort fFlags; public int aborted; public IntPtr mappings; public string title; }\n")
                .append("[DllImport(\"shell32.dll\", CharSet=CharSet.Unicode)] public static extern int SHFileOperation(ref Op op);\n")
                .append("public static int Send(string path) { var op=new Op(); op.wFunc=3; op.pFrom=path+\"\\0\\0\"; op.fFlags=0x54; return SHFileOperation(ref op); } }\n")
                .append("'@; $paths=@(");
        for (int i = 0; i < files.size(); i++) {
            if (i > 0) script.append(',');
            script.append('\'').append(files.get(i).toAbsolutePath().normalize()
                    .toString().replace("'", "''")).append('\'');
        }
        script.append("); $ok=0; $failed=0; foreach($p in $paths){ try { if([OneClickRecycle]::Send($p) -eq 0){$ok++}else{$failed++} } catch {$failed++} }; ")
                .append("Write-Output ($ok.ToString() + ',' + $failed.ToString())");
        String encoded = Base64.getEncoder().encodeToString(
                script.toString().getBytes(StandardCharsets.UTF_16LE));
        try {
            Process process = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive",
                    "-EncodedCommand", encoded)
                    .redirectErrorStream(true).start();
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            process.waitFor();
            String[] counts = output.split(",");
            if (counts.length == 2) {
                return new RecycleResult(parseInt(counts[0]), parseInt(counts[1]));
            }
        } catch (Exception ex) {
            append("Native Recycle Bin call failed: " + ex.getMessage());
        }
        return new RecycleResult(0, files.size());
    }

    private void deletePathToRecycleBin(Path target) {
        boolean directory = Files.isDirectory(target);
        int answer = JOptionPane.showConfirmDialog(this,
                "Move this " + (directory ? "folder" : "file")
                        + " to the Windows Recycle Bin?\n" + target,
                "Confirm delete", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (answer != JOptionPane.YES_OPTION) return;

        progressBar.setIndeterminate(false);
        progressBar.setMinimum(0);
        progressBar.setMaximum(1);
        progressBar.setValue(0);
        progressBar.setString("Sending 0 / 1");
        statusLabel.setText("Sending " + (directory ? "folder" : "file") + " to Recycle Bin...");
        SwingWorker<RecycleResult, Void> worker = new SwingWorker<>() {
            @Override
            protected RecycleResult doInBackground() {
                return sendFilesToRecycleBin(List.of(target));
            }

            @Override
            protected void done() {
                progressBar.setIndeterminate(false);
                try {
                    RecycleResult result = get();
                    boolean removedFromSource = !Files.exists(target);
                    if (result.sent() > 0 || removedFromSource) {
                        currentSearchMatches.removeIf(path -> path.equals(target) || !Files.exists(path));
                        refreshFiles();
                        fileTable.revalidate();
                        fileTable.repaint();
                        progressBar.setValue(1);
                        progressBar.setString("Complete: 1 / 1");
                        statusLabel.setText("1 " + (directory ? "folder" : "file")
                                + " moved to Recycle Bin; file explorer refreshed");
                        append("Moved to Windows Recycle Bin: " + target
                                + (result.sent() == 0 ? " (verified after Windows response)" : ""));
                        recordActivity("Delete file", currentDir, "Completed",
                                "Sent to Windows Recycle Bin: " + target);
                        showOperationCompletedDialog((directory ? "Folder" : "File")
                                        + " moved to Recycle Bin", 1, 0,
                                "The " + (directory ? "folder" : "file")
                                        + " can be restored from the Windows Recycle Bin.");
                    } else {
                        progressBar.setValue(0);
                        progressBar.setString("Failed: 0 / 1");
                        statusLabel.setText("File was not moved to Recycle Bin");
                        append("Recycle Bin rejected: " + target);
                        showOperationCompletedDialog("Delete failed", 0, 1,
                                "Windows did not accept the file for the Recycle Bin.");
                    }
                } catch (Exception ex) {
                    progressBar.setValue(0);
                    progressBar.setString("Failed: 0 / 1");
                    statusLabel.setText("Recycle Bin operation failed");
                    append("Recycle Bin error: " + ex.getMessage());
                }
            }
        };
        worker.execute();
    }

    private RecycleResult sendFilesToRecycleBinWithShell(List<Path> files) {
        StringBuilder script = new StringBuilder()
                .append("$paths=@(");
        for (int i = 0; i < files.size(); i++) {
            if (i > 0) script.append(',');
            script.append('\'').append(files.get(i).toAbsolutePath().normalize()
                    .toString().replace("'", "''")).append('\'');
        }
        script.append("); $shell=New-Object -ComObject Shell.Application; $ok=0; $failed=0; ")
                .append("foreach($p in $paths){ try { $folder=$shell.Namespace((Split-Path -Parent $p)); ")
                .append("$item=$folder.ParseName((Split-Path -Leaf $p)); if($null -eq $item){throw 'File not found'}; ")
                .append("$item.InvokeVerb('delete'); $ok++ } catch { $failed++ } }; ")
                .append("Write-Output ($ok.ToString() + ',' + $failed.ToString())");
        String encoded = Base64.getEncoder().encodeToString(
                script.toString().getBytes(StandardCharsets.UTF_16LE));
        try {
            Process process = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive",
                    "-EncodedCommand", encoded)
                    .redirectErrorStream(true).start();
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            process.waitFor();
            String[] counts = output.split(",");
            if (counts.length == 2) {
                return new RecycleResult(parseInt(counts[0]), parseInt(counts[1]));
            }
        } catch (Exception ex) {
            append("Windows Shell Recycle Bin fallback failed: " + ex.getMessage());
        }
        return new RecycleResult(0, files.size());
    }

    private void moveDuplicatesToReview() {
        List<Path> victims = duplicateVictims("one");
        if (victims.isEmpty()) return;
        JFileChooser chooser = new JFileChooser(currentDir.toFile());
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        chooser.setDialogTitle("Choose review folder for duplicates");
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        Path destination = chooser.getSelectedFile().toPath().toAbsolutePath().normalize().resolve("Duplicate_Review");
        try {
            List<MoveRecord> plan = buildMovePlan(victims, destination, new HashSet<>(), new HashSet<>());
            if (plan.isEmpty()) return;
            if (showMovePreview("duplicate-move", plan)) {
                executeMovePlan("duplicate-move", plan);
                recordActivity("Move duplicate files", currentDir, "Started",
                        "Review folder: " + destination + "; files: " + plan.size());
            }
        } catch (IOException ex) {
            append("Duplicate move error: " + ex.getMessage());
        }
    }

    private void searchByExtension(List<String> args) throws IOException {
        requireArgs(args, 1, "search-ext <extension>");
        String extension = args.getFirst().replaceFirst("^\\*?\\.?", "");
        printMatches(findByExtensions(false, extension));
    }

    private void copyNameMatches(List<String> args) throws IOException {
        requireArgs(args, 2, "copy-name <pattern> <destination-folder>");
        Path destination = resolve(args.get(1));
        Files.createDirectories(destination);
        List<Path> matches = findMatching(args.getFirst(), true, true);
        int copied = 0;
        for (Path source : matches) {
            Files.copy(source, uniqueDestination(destination.resolve(source.getFileName())), StandardCopyOption.COPY_ATTRIBUTES);
            copied++;
        }
        append("Copied matching files to " + destination + ": " + copied);
    }

    private List<MoveRecord> buildSortAllPlan(Set<Path> usedSources, Set<Path> reservedDestinations) throws IOException {
        List<MoveRecord> plan = new ArrayList<>();
        plan.addAll(buildMovePlan(findSortableByExtensions("mp3", "wav", "flac", "m4a", "aac", "ogg", "wma"), "My_audio", usedSources, reservedDestinations));
        plan.addAll(buildMovePlan(findSortableByExtensions("mp4", "mov", "avi", "wmv", "mkv", "flv", "mpeg", "mpg", "3gp", "webm"), "My_video", usedSources, reservedDestinations));
        plan.addAll(buildMovePlan(findSortableByExtensions("jpg", "jpeg", "png", "gif", "bmp"), "All_Photo", usedSources, reservedDestinations));
        plan.addAll(buildMovePlan(findSortableByExtensions("pdf"), "My_pdf", usedSources, reservedDestinations));
        plan.addAll(buildMovePlan(findSortableByExtensions("exe", "msi"), "My_software", usedSources, reservedDestinations));
        plan.addAll(buildMovePlan(findSortableByExtensions("rar"), "My_Rar", usedSources, reservedDestinations));
        plan.addAll(buildMovePlan(findSortableByExtensions("txt"), "My_txt", usedSources, reservedDestinations));
        return plan;
    }

    private List<MoveRecord> buildMovePlan(List<Path> sources, String folderName, Set<Path> usedSources, Set<Path> reservedDestinations) throws IOException {
        return buildMovePlan(sources, currentDir.resolve(folderName), usedSources, reservedDestinations);
    }

    private List<MoveRecord> buildMovePlan(List<Path> sources, Path destinationFolderPath, Set<Path> usedSources,
                                           Set<Path> reservedDestinations) throws IOException {
        Path destinationFolder = destinationFolderPath.toAbsolutePath().normalize();
        List<MoveRecord> plan = new ArrayList<>();
        for (Path rawSource : sources) {
            Path source = rawSource.toAbsolutePath().normalize();
            if (!Files.isRegularFile(source) || source.startsWith(destinationFolder) || usedSources.contains(source)) {
                continue;
            }
            Path destination = uniqueDestination(destinationFolder.resolve(source.getFileName()), reservedDestinations);
            plan.add(new MoveRecord(source, destination.toAbsolutePath().normalize()));
            usedSources.add(source);
            reservedDestinations.add(destination.toAbsolutePath().normalize());
        }
        return plan;
    }

    private String displayTransferPath(Path path) {
        Path normalized = path.toAbsolutePath().normalize();
        if (normalized.startsWith(currentDir)) {
            return currentDir.relativize(normalized).toString();
        }
        return normalized.toString();
    }

    private void runMovePlanWithPreview(String label, List<MoveRecord> plan) throws IOException {
        if (plan.isEmpty()) {
            append("No files matched for " + label + ".");
            resetProgress();
            return;
        }
        if (!showMovePreview(label, plan)) {
            append("Sort cancelled before moving files.");
            resetProgress();
            return;
        }
        executeMovePlan(label, plan);
    }

    private boolean showMovePreview(String label, List<MoveRecord> plan) {
        DefaultTableModel model = new ReadOnlyTableModel("From", "To", "Duplicate Handling");
        plan.stream().limit(500).forEach(record -> model.addRow(new Object[]{
                displayTransferPath(record.source()),
                displayTransferPath(record.destination()),
                record.source().getFileName().equals(record.destination().getFileName()) ? "Original name" : "Renamed safely"
        }));

        JTable previewTable = new JTable(model);
        previewTable.setAutoCreateRowSorter(true);
        JScrollPane scrollPane = new JScrollPane(previewTable);
        scrollPane.setPreferredSize(new Dimension(820, 360));
        String action = label.startsWith("copy-") ? "copy" : "move";
        String message = "Preview for " + label + "\nFiles to " + action + ": " + plan.size()
                + "\nNo files will be deleted. Existing files will not be overwritten.";
        int answer = JOptionPane.showConfirmDialog(this,
                new Object[]{message, scrollPane},
                "Preview " + action,
                JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE);
        return answer == JOptionPane.OK_OPTION;
    }

    private void showAboutDialog() {
        JDialog dialog = new JDialog(this, "About OneClick File Sorter", true);
        dialog.setUndecorated(true);

        JPanel root = new JPanel(new BorderLayout(0, 14));
        root.setBackground(APP_BACKGROUND);
        root.setBorder(BorderFactory.createLineBorder(new Color(61, 91, 126), 1));

        JPanel titleBar = new JPanel(new BorderLayout());
        titleBar.setBackground(new Color(30, 34, 40));
        titleBar.setBorder(new EmptyBorder(10, 14, 10, 14));
        JLabel title = new JLabel("About OneClick File Sorter");
        title.setForeground(TEXT_DARK);
        title.setFont(uiFont(Font.BOLD, 15f));
        titleBar.add(title, BorderLayout.WEST);
        root.add(titleBar, BorderLayout.NORTH);

        JPanel content = new JPanel(new BorderLayout(0, 12));
        content.setOpaque(false);
        content.setBorder(new EmptyBorder(8, 22, 18, 22));

        JPanel identity = new JPanel(new FlowLayout(FlowLayout.CENTER, 12, 0));
        identity.setOpaque(false);
        identity.add(new JLabel(new ActionIcon("folder", new Color(255, 205, 70), 48)));
        JPanel identityText = new JPanel();
        identityText.setOpaque(false);
        identityText.setLayout(new BoxLayout(identityText, BoxLayout.Y_AXIS));
        JLabel appName = new JLabel("OneClick File Sorter");
        appName.setForeground(Color.WHITE);
        appName.setFont(uiFont(Font.BOLD, 21f));
        JLabel version = new JLabel("Version 1.0.0");
        version.setForeground(TEXT_MUTED);
        version.setFont(uiFont(Font.PLAIN, 13f));
        identityText.add(appName);
        identityText.add(version);
        identity.add(identityText);
        content.add(identity, BorderLayout.NORTH);

        JPanel information = new JPanel();
        information.setOpaque(false);
        information.setLayout(new BoxLayout(information, BoxLayout.Y_AXIS));
        JSeparator separator = new JSeparator();
        separator.setForeground(BORDER_COLOR);
        information.add(separator);
        JLabel designed = new JLabel("Designed & Developed by");
        designed.setAlignmentX(Component.CENTER_ALIGNMENT);
        designed.setForeground(Color.WHITE);
        designed.setFont(uiFont(Font.BOLD, 15f));
        information.add(Box.createVerticalStrut(10));
        information.add(designed);
        JLabel developer = new JLabel("Alok Ranjan");
        developer.setAlignmentX(Component.CENTER_ALIGNMENT);
        developer.setForeground(new Color(30, 169, 240));
        developer.setFont(uiFont(Font.BOLD, 28f));
        information.add(Box.createVerticalStrut(3));
        information.add(developer);
        JTextArea description = new JTextArea(
                "A smart file organization tool to sort, manage\nand clean your files in one click.");
        description.setEditable(false);
        description.setOpaque(true);
        description.setBackground(APP_BACKGROUND);
        description.setForeground(Color.WHITE);
        description.setFont(uiFont(Font.PLAIN, 13f));
        description.setLineWrap(true);
        description.setWrapStyleWord(true);
        description.setAlignmentX(Component.CENTER_ALIGNMENT);
        description.setBorder(new EmptyBorder(6, 4, 6, 4));
        information.add(Box.createVerticalStrut(8));
        information.add(description);
        JLabel email = new JLabel("Email: Alok7793@gmail.com");
        email.setAlignmentX(Component.CENTER_ALIGNMENT);
        email.setForeground(TEXT_MUTED);
        email.setFont(uiFont(Font.PLAIN, 12f));
        information.add(Box.createVerticalStrut(8));
        information.add(email);
        information.add(Box.createVerticalStrut(12));
        information.add(new JSeparator());
        content.add(information, BorderLayout.CENTER);

        JPanel bottom = new JPanel(new BorderLayout(8, 0));
        bottom.setOpaque(false);
        JLabel copyright = new JLabel("© 2026 Alok. All rights reserved.");
        copyright.setForeground(TEXT_MUTED);
        copyright.setFont(uiFont(Font.PLAIN, 12f));
        bottom.add(copyright, BorderLayout.WEST);
        JButton ok = new JButton("OK");
        ok.setFocusPainted(false);
        ok.setFont(uiFont(Font.BOLD, 12f));
        ok.addActionListener(event -> dialog.dispose());
        bottom.add(ok, BorderLayout.EAST);
        content.add(bottom, BorderLayout.SOUTH);
        root.add(content, BorderLayout.CENTER);

        dialog.setContentPane(root);
        dialog.setSize(430, 390);
        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);
    }

    private void showOperationCompletedDialog(String title, int affected, int skipped, String details) {
        JDialog dialog = new JDialog(this, title, true);
        dialog.setUndecorated(true);

        JPanel root = new JPanel(new BorderLayout(0, 14));
        root.setBackground(APP_BACKGROUND);
        root.setOpaque(true);
        root.setBorder(BorderFactory.createLineBorder(BORDER_COLOR));

        JPanel titleBar = new JPanel(new BorderLayout());
        titleBar.setBackground(new Color(30, 34, 40));
        titleBar.setBorder(new EmptyBorder(12, 16, 12, 16));
        JLabel titleLabel = new JLabel(title);
        titleLabel.setForeground(TEXT_DARK);
        titleLabel.setFont(uiFont(Font.BOLD, 16f));
        titleBar.add(titleLabel, BorderLayout.WEST);
        root.add(titleBar, BorderLayout.NORTH);

        JPanel content = new JPanel(new BorderLayout(0, 8));
        content.setBackground(APP_BACKGROUND);
        content.setOpaque(true);
        content.setBorder(new EmptyBorder(4, 18, 18, 18));
        JPanel completedRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        completedRow.setOpaque(false);
        completedRow.add(new JLabel(new ActionIcon("check", new Color(76, 194, 113), 26)));
        JLabel completedLabel = new JLabel("Operation completed");
        completedLabel.setForeground(Color.WHITE);
        completedLabel.setFont(uiFont(Font.BOLD, 15f));
        completedRow.add(completedLabel);
        content.add(completedRow, BorderLayout.NORTH);

        JLabel countLabel = new JLabel(affected + " file(s) processed");
        countLabel.setForeground(Color.WHITE);
        countLabel.setFont(uiFont(Font.BOLD, 24f));

        JTextArea detailsArea = new JTextArea(details + "\nSkipped: " + skipped);
        detailsArea.setEditable(false);
        detailsArea.setLineWrap(true);
        detailsArea.setWrapStyleWord(true);
        detailsArea.setBackground(APP_BACKGROUND);
        detailsArea.setOpaque(true);
        detailsArea.setForeground(Color.WHITE);
        detailsArea.setFont(uiFont(Font.PLAIN, 13f));
        JPanel operationInfo = new JPanel(new BorderLayout(0, 8));
        operationInfo.setBackground(APP_BACKGROUND);
        operationInfo.setOpaque(true);
        operationInfo.add(countLabel, BorderLayout.NORTH);
        operationInfo.add(detailsArea, BorderLayout.CENTER);
        content.add(operationInfo, BorderLayout.CENTER);

        JButton done = new JButton("Done");
        done.setForeground(TEXT_DARK);
        done.setBackground(CARD_BACKGROUND);
        done.setFocusPainted(false);
        done.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER_COLOR),
                new EmptyBorder(7, 20, 7, 20)));
        done.setFont(uiFont(Font.BOLD, 13f));
        JPanel actionPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        actionPanel.setOpaque(false);
        actionPanel.add(done);
        content.add(actionPanel, BorderLayout.SOUTH);
        root.add(content, BorderLayout.CENTER);

        done.addActionListener(e -> dialog.dispose());
        dialog.setContentPane(root);
        dialog.getRootPane().setBackground(APP_BACKGROUND);
        dialog.setSize(470, 245);
        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);
    }

    private void executeMovePlan(String label, List<MoveRecord> plan) throws IOException {
        progressBar.setMinimum(0);
        progressBar.setMaximum(plan.size());
        progressBar.setValue(0);
        progressBar.setString("Moving 0 / " + plan.size());
        statusLabel.setText("Sorting...");
        SwingWorker<TransferResult, Integer> worker = new SwingWorker<>() {
            @Override
            protected TransferResult doInBackground() {
                List<MoveRecord> movedRecords = new ArrayList<>();
                int skipped = 0;
                for (int i = 0; i < plan.size(); i++) {
                    if (stopTransferRequested) {
                        break;
                    }
                    MoveRecord record = plan.get(i);
                    try {
                        if (record.destination().getParent() != null) {
                            Files.createDirectories(record.destination().getParent());
                        }
                        if (!Files.exists(record.source())) {
                            skipped++;
                        } else {
                            Files.move(record.source(), record.destination());
                            movedRecords.add(record);
                        }
                    } catch (IOException ex) {
                        skipped++;
                    }
                    publish(i + 1);
                }
                return new TransferResult(movedRecords, skipped, stopTransferRequested);
            }

            @Override
            protected void process(List<Integer> progress) {
                int current = progress.get(progress.size() - 1);
                progressBar.setValue(current);
                progressBar.setString("Moving " + current + " / " + plan.size());
            }

            @Override
            protected void done() {
                try {
                    TransferResult result = get();
                    saveUndoBatch(label, result.records(), result.skipped(), "move");
                    progressBar.setValue(result.cancelled() ? progressBar.getValue() : plan.size());
                    progressBar.setString(result.cancelled() ? "Stopped" : "Complete");
                    boolean duplicateMove = label.startsWith("duplicate-move");
                    boolean duplicateRecovery = label.startsWith("duplicate-delete");
                    boolean duplicateFallback = label.startsWith("duplicate-fallback");
                    statusLabel.setText(result.cancelled()
                            ? "Stopped"
                            : (label.startsWith("move-search-results")
                            ? result.records().size() + " files moved"
                            : duplicateMove || duplicateRecovery || duplicateFallback
                            ? result.records().size() + " duplicates moved"
                            : result.records().size() + " files organized"));
                    append((result.cancelled() ? "Sort stopped. " : "Sort complete. ")
                            + "Moved=" + result.records().size() + ", skipped=" + result.skipped());
                    finishTransfer();
                    if (!result.cancelled()) {
                        showOperationCompletedDialog(duplicateMove || duplicateRecovery || duplicateFallback
                                        ? "Duplicates moved" : "Files organized",
                                result.records().size(), result.skipped(), duplicateMove
                                ? "Duplicate files were moved into the review folder."
                                : duplicateRecovery
                                ? "Duplicate files were moved into Duplicate_Trash and can be restored with Undo Last Sort."
                                : duplicateFallback
                                ? "Windows rejected Recycle Bin removal for some files. They were moved into Duplicate_Review and can be restored with Undo Last Sort."
                                : "The selected files were moved into their organized folders.");
                    }
                    refreshFiles();
                } catch (Exception ex) {
                    finishTransfer();
                    statusLabel.setText("Transfer failed");
                    append("Move error: " + ex.getMessage());
                }
            }
        };
        beginTransfer(worker);
    }

    private void undoLastSort() throws IOException {
        List<HistoryBatch> batches = readHistory();
        List<HistoryBatch> activeBatches = batches.stream()
                .filter(batch -> !batch.undone)
                .toList();
        if (activeBatches.isEmpty()) {
            append("No undoable sort history found.");
            return;
        }

        int firstUndoable = Math.max(0, activeBatches.size() - MAX_UNDO_BATCHES);
        HistoryBatch batch = activeBatches.get(activeBatches.size() - 1);
        if (activeBatches.size() - 1 < firstUndoable) {
            append("The latest sort is outside the undo window.");
            return;
        }

        if (batch.records.isEmpty()) {
            append("The latest sort has no recorded file moves.");
            return;
        }

        int answer = showBatchDetailsDialog(batch, true);
        if (answer != JOptionPane.YES_OPTION) {
            append("Undo cancelled.");
            return;
        }

        int restored = 0;
        int skipped = 0;
        for (int i = batch.records.size() - 1; i >= 0; i--) {
            MoveRecord record = batch.records.get(i);
            if (!Files.exists(record.destination())) {
                append("Skipped missing sorted file: " + record.destination());
                skipped++;
                continue;
            }
            if (Files.exists(record.source())) {
                append("Skipped because original path already exists: " + record.source());
                skipped++;
                continue;
            }
            if (record.source().getParent() != null) {
                Files.createDirectories(record.source().getParent());
            }
            Files.move(record.destination(), record.source());
            restored++;
        }

        int removedFolders = removeEmptyOperationFolders(batch, true);

        Path logFile = historyLogFile();
        Files.writeString(logFile,
                "UNDO\t" + batch.id + "\t" + System.currentTimeMillis()
                        + "\t" + restored + "\t" + skipped + System.lineSeparator(),
                StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        append("Undo complete for " + batch.label + ". Restored=" + restored
                + ", skipped=" + skipped + ", empty folders removed=" + removedFolders);
        statusLabel.setText(restored + " files restored");
        showOperationCompletedDialog("Undo completed", restored, skipped,
                removedFolders + " empty operation folder(s) removed.");
    }

    private void showUndoHistory() {
        try {
            List<HistoryBatch> batches = readHistory();
            if (batches.isEmpty()) {
                JOptionPane.showMessageDialog(this, "No sort history found yet.", "Undo History", JOptionPane.INFORMATION_MESSAGE);
                return;
            }
            List<HistoryBatch> active = batches.stream().filter(batch -> !batch.undone).toList();
            int firstUndoable = Math.max(0, active.size() - MAX_UNDO_BATCHES);
            DefaultTableModel model = new ReadOnlyTableModel(
                    "Undo level", "Operation", "Date", "Source folder", "Destinations",
                    "Moved", "Skipped", "Undone at", "Status");
            for (int i = batches.size() - 1, undoLevel = 1; i >= 0; i--, undoLevel++) {
                HistoryBatch batch = batches.get(i);
                int activeIndex = active.indexOf(batch);
                boolean undoable = !batch.undone && activeIndex >= firstUndoable;
                String status = batch.undone ? "Undone" : undoable
                        ? (activeIndex == active.size() - 1 ? "Next undo" : "Undoable")
                        : "History only";
                model.addRow(new Object[]{
                        batch.undone ? "-" : undoLevel,
                        batch.label,
                        new java.util.Date(batch.time).toString(),
                        batch.sourceFolder,
                        batch.destinations,
                        batch.moved,
                        batch.skipped,
                        batch.undone ? new java.util.Date(batch.undoTime).toString() : "-",
                        status
                });
            }
            JTable historyTable = new JTable(model);
            historyTable.setAutoCreateRowSorter(true);
            JScrollPane scrollPane = new JScrollPane(historyTable);
            scrollPane.setPreferredSize(new Dimension(1080, 340));
            JPanel historyContent = new JPanel(new BorderLayout(0, 10));
            int undoableCount = Math.max(0, active.size() - firstUndoable);
            JLabel historySummary = new JLabel(undoableCount + " undo level(s) available. "
                    + "Undo runs newest to oldest. History is stored globally for this app.");
            historySummary.setFont(uiFont(Font.PLAIN, 13f));
            historySummary.setForeground(TEXT_MUTED);
            historyContent.add(historySummary, BorderLayout.NORTH);
            historyContent.add(scrollPane, BorderLayout.CENTER);
            JOptionPane.showMessageDialog(this, historyContent, "Undo History", JOptionPane.INFORMATION_MESSAGE);
        } catch (Exception ex) {
            append("Error reading undo history: " + ex.getMessage());
        }
    }

    private void showOperationHistory() {
        try {
            Path logFile = activityLogFile();
            DefaultTableModel activityModel = new ReadOnlyTableModel("Time", "Operation", "Folder", "Status", "Details");
            if (Files.exists(logFile)) {
                List<String> lines = Files.readAllLines(logFile, StandardCharsets.UTF_8);
                for (int i = lines.size() - 1; i >= 0; i--) {
                    String[] parts = lines.get(i).split("\t");
                    if (parts.length >= 6 && parts[0].equals("ACTIVITY")) {
                        activityModel.addRow(new Object[]{
                                new java.util.Date(parseLong(parts[1])).toString(),
                                decode(parts[2]),
                                decode(parts[3]),
                                decode(parts[4]),
                                decode(parts[5])
                        });
                    }
                }
            }
            List<HistoryBatch> batches = readHistory();
            if (activityModel.getRowCount() == 0 && batches.isEmpty()) {
                JOptionPane.showMessageDialog(this, "No operations recorded yet.",
                        "Operation History", JOptionPane.INFORMATION_MESSAGE);
                return;
            }

            JTable activityTable = new JTable(activityModel);
            activityTable.setAutoCreateRowSorter(true);
            JScrollPane activityScroll = new JScrollPane(activityTable);

            List<HistoryBatch> displayBatches = new ArrayList<>();
            DefaultTableModel fileModel = new ReadOnlyTableModel(
                    "Operation", "Date", "Source folder", "Destination", "Files", "Status");
            for (int i = batches.size() - 1; i >= 0; i--) {
                HistoryBatch batch = batches.get(i);
                displayBatches.add(batch);
                fileModel.addRow(new Object[]{
                        batch.label,
                        new java.util.Date(batch.time).toString(),
                        batch.sourceFolder,
                        batch.destinations,
                        batch.records.size(),
                        batch.undone ? "Undone" : "Available"
                });
            }
            JTable fileTable = new JTable(fileModel);
            fileTable.setAutoCreateRowSorter(true);
            fileTable.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent event) {
                    if (event.getClickCount() == 2 && fileTable.getSelectedRow() >= 0) {
                        int modelRow = fileTable.convertRowIndexToModel(fileTable.getSelectedRow());
                        showBatchDetailsDialog(displayBatches.get(modelRow), false);
                    }
                }
            });
            JScrollPane fileScroll = new JScrollPane(fileTable);

            JTabbedPane tabs = new JTabbedPane();
            tabs.addTab("All Operations", activityScroll);
            tabs.addTab("File Operations", fileScroll);
            tabs.setPreferredSize(new Dimension(1080, 420));
            JOptionPane.showMessageDialog(this, tabs,
                    "Operation History", JOptionPane.INFORMATION_MESSAGE);
        } catch (Exception ex) {
            append("Error reading operation history: " + ex.getMessage());
        }
    }

    private int showBatchDetailsDialog(HistoryBatch batch, boolean confirmUndo) {
        DefaultTableModel model = new ReadOnlyTableModel(
                "Original path", "Current path", "File status", "Undo result");
        for (MoveRecord record : batch.records) {
            boolean currentExists = Files.exists(record.destination());
            String undoResult = batch.kind.equals("copy")
                    ? "Delete copied file"
                    : "Move back to original path";
            model.addRow(new Object[]{
                    record.source().toString(),
                    record.destination().toString(),
                    currentExists ? "Current file exists" : "Current file missing",
                    undoResult
            });
        }
        JTable detailsTable = new JTable(model);
        detailsTable.setAutoCreateRowSorter(true);
        detailsTable.setAutoResizeMode(JTable.AUTO_RESIZE_SUBSEQUENT_COLUMNS);
        detailsTable.getColumnModel().getColumn(0).setPreferredWidth(360);
        detailsTable.getColumnModel().getColumn(1).setPreferredWidth(360);
        detailsTable.getColumnModel().getColumn(2).setPreferredWidth(150);
        detailsTable.getColumnModel().getColumn(3).setPreferredWidth(170);
        JScrollPane scrollPane = new JScrollPane(detailsTable);
        String summary = (batch.kind.equals("copy") ? "Copy" : "Move") + " operation: " + batch.label
                + "\nSource folder: " + batch.sourceFolder
                + "\nDestination folders: " + batch.destinations
                + "\nFiles recorded: " + batch.records.size()
                + "\nCurrent status: " + (batch.undone ? "Already undone" : "Available");
        JDialog dialog = new JDialog(this,
                confirmUndo ? "Review Before Undo" : "Operation File Details", true);
        JPanel root = new JPanel(new BorderLayout(0, 10));
        root.setBackground(APP_BACKGROUND);
        root.setBorder(new EmptyBorder(14, 14, 12, 14));
        JTextArea summaryArea = new JTextArea(summary);
        summaryArea.setEditable(false);
        summaryArea.setLineWrap(true);
        summaryArea.setWrapStyleWord(true);
        summaryArea.setBackground(APP_BACKGROUND);
        summaryArea.setForeground(TEXT_DARK);
        summaryArea.setFont(uiFont(Font.PLAIN, 13f));
        summaryArea.setBorder(new EmptyBorder(0, 0, 4, 0));
        root.add(summaryArea, BorderLayout.NORTH);
        root.add(scrollPane, BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        JButton primary = new JButton(confirmUndo ? "Undo" : "Done");
        JButton cancel = new JButton("Cancel");
        primary.setFocusPainted(false);
        cancel.setFocusPainted(false);
        final int[] answer = {confirmUndo ? JOptionPane.NO_OPTION : JOptionPane.OK_OPTION};
        primary.addActionListener(event -> {
            answer[0] = confirmUndo ? JOptionPane.YES_OPTION : JOptionPane.OK_OPTION;
            dialog.dispose();
        });
        cancel.addActionListener(event -> {
            answer[0] = JOptionPane.NO_OPTION;
            dialog.dispose();
        });
        if (confirmUndo) {
            actions.add(cancel);
        }
        actions.add(primary);
        root.add(actions, BorderLayout.SOUTH);
        dialog.setContentPane(root);
        Rectangle screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        int width = Math.min(1000, Math.max(720, screen.width - 80));
        int height = Math.min(650, Math.max(440, screen.height - 120));
        dialog.setSize(width, height);
        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);
        return answer[0];
    }

    private void chooseFolder() {
        JFileChooser chooser = new JFileChooser(currentDir.toFile());
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        chooser.setDialogTitle("Choose folder to organize");
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            currentDir = chooser.getSelectedFile().toPath().toAbsolutePath().normalize();
            append("Folder selected: " + currentDir);
            refreshFiles();
        }
    }

    private void openPresetFolder(String folderName) {
        Path target = Paths.get(System.getProperty("user.home"), folderName).toAbsolutePath().normalize();
        if (!Files.isDirectory(target)) {
            append("Preset folder not found: " + target);
            return;
        }
        currentDir = target;
        append("Opened preset folder: " + currentDir);
        refreshFiles();
    }

    private void refreshBreadcrumbs() {
        breadcrumbPanel.removeAll();
        Path root = currentDir.getRoot();
        if (root == null) {
            breadcrumbPanel.revalidate();
            breadcrumbPanel.repaint();
            return;
        }

        addBreadcrumbButton("This PC", root);
        JLabel driveSeparator = new JLabel(">");
        driveSeparator.setForeground(TEXT_MUTED);
        driveSeparator.setFont(uiFont(Font.PLAIN, 13f));
        breadcrumbPanel.add(driveSeparator);
        String driveLabel = "Local Disk (" + root.toString().replace("\\", "") + ")";
        addBreadcrumbButton(driveLabel, root);
        Path accumulated = root;
        for (Path part : currentDir) {
            accumulated = accumulated.resolve(part);
            JLabel separator = new JLabel(">");
            separator.setForeground(TEXT_MUTED);
            separator.setFont(uiFont(Font.PLAIN, 13f));
            breadcrumbPanel.add(separator);
            addBreadcrumbButton(part.toString(), accumulated);
        }
        breadcrumbPanel.revalidate();
        breadcrumbPanel.repaint();
    }

    private void addBreadcrumbButton(String label, Path target) {
        JButton button = new JButton(label);
        button.setForeground(TEXT_DARK);
        button.setBackground(CARD_BACKGROUND);
        button.setFont(uiFont(Font.PLAIN, 13f));
        button.setFocusPainted(false);
        button.setBorder(new EmptyBorder(3, 6, 3, 6));
        button.addActionListener(e -> {
            if (Files.isDirectory(target)) {
                currentDir = target.toAbsolutePath().normalize();
                refreshFiles();
            }
        });
        breadcrumbPanel.add(button);
    }

    void showFileContextMenu(MouseEvent event) {
        int viewRow = fileTable.rowAtPoint(event.getPoint());
        if (viewRow < 0) {
            return;
        }
        fileTable.setRowSelectionInterval(viewRow, viewRow);
        int modelRow = fileTable.convertRowIndexToModel(viewRow);
        Path target = pathForTableModelRow(modelRow);

        JPopupMenu menu = new JPopupMenu();
        JMenuItem openItem = new JMenuItem("Open");
        openItem.addActionListener(e -> openSelectedItem());
        menu.add(openItem);

        JMenuItem explorerItem = new JMenuItem("Open in Windows Explorer");
        explorerItem.addActionListener(e -> openInWindowsExplorer(target));
        menu.add(explorerItem);
        menu.addSeparator();

        JMenuItem renameItem = new JMenuItem("Rename");
        renameItem.addActionListener(e -> renamePath(target));
        menu.add(renameItem);

        JMenuItem copyPathItem = new JMenuItem("Copy path");
        copyPathItem.addActionListener(e -> copyPathToClipboard(target));
        menu.add(copyPathItem);

        menu.addSeparator();
        JMenuItem deleteItem = new JMenuItem("Delete");
        deleteItem.setForeground(DANGER_RED);
        deleteItem.addActionListener(e -> {
            deletePathToRecycleBin(target);
        });
        menu.add(deleteItem);
        menu.show(fileTable, event.getX(), event.getY());
    }

    private void openInWindowsExplorer(Path target) {
        if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
            append("Windows Explorer is not available.");
            return;
        }
        Path explorerTarget = Files.isDirectory(target) ? target : target.getParent();
        if (explorerTarget == null) {
            append("No containing folder found for: " + target.getFileName());
            return;
        }
        try {
            Desktop.getDesktop().open(explorerTarget.toFile());
            append("Opened in Windows Explorer: " + explorerTarget);
        } catch (IOException | UnsupportedOperationException | SecurityException ex) {
            append("Could not open Windows Explorer: " + ex.getMessage());
        }
    }

    private void renamePath(Path target) {
        if (!Files.exists(target) || target.getFileName() == null) {
            append("Cannot rename missing item: " + target);
            return;
        }
        String newName = JOptionPane.showInputDialog(this,
                "New name:", target.getFileName().toString());
        if (newName == null || newName.isBlank() || newName.equals(target.getFileName().toString())) {
            return;
        }
        try {
            Path renamedTarget = target.resolveSibling(newName.trim());
            Files.move(target, renamedTarget);
            append("Renamed to: " + newName.trim());
            if (!currentSearchMatches.isEmpty()) {
                currentSearchMatches.replaceAll(path -> path.equals(target) ? renamedTarget : path);
                showPathsInFileTable(currentSearchMatches);
                setContextualActionsVisible(true);
                updateFileSummary();
            } else {
                refreshFiles();
            }
        } catch (IOException ex) {
            append("Rename error: " + ex.getMessage());
        }
    }

    private void copyPathToClipboard(Path target) {
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(
                new java.awt.datatransfer.StringSelection(target.toString()), null);
        append("Copied path: " + target);
    }

    private void resetProgress() {
        statusLabel.setText("Ready");
        progressBar.setValue(0);
        progressBar.setString("Ready");
    }

    private void stopActiveTransfer() {
        if (activeTransfer != null && !activeTransfer.isDone()) {
            stopTransferRequested = true;
            stopButton.setEnabled(false);
            statusLabel.setText("Stopping...");
        }
    }

    private void beginTransfer(SwingWorker<TransferResult, Integer> worker) {
        stopTransferRequested = false;
        activeTransfer = worker;
        stopButton.setEnabled(true);
        worker.execute();
    }

    private void finishTransfer() {
        activeTransfer = null;
        stopTransferRequested = false;
        stopButton.setEnabled(false);
    }

    private void repaintProgressBar() {
        progressBar.setVisible(true);
        progressBar.revalidate();
        progressBar.repaint();
        progressBar.paintImmediately(0, 0, progressBar.getWidth(), progressBar.getHeight());
        if (progressBar.getParent() instanceof JComponent parent) {
            parent.paintImmediately(0, 0, parent.getWidth(), parent.getHeight());
        }
        Toolkit.getDefaultToolkit().sync();
    }

    void openSelectedItem() {
        int selectedRow = fileTable.getSelectedRow();
        if (selectedRow < 0) {
            return;
        }

        int row = fileTable.convertRowIndexToModel(selectedRow);
        if (row < 0) {
            return;
        }
        Path target = pathForTableModelRow(row);
        if (Files.isDirectory(target)) {
            currentDir = target;
            refreshFiles();
            return;
        }

        if (!Files.isRegularFile(target)) {
            append("Cannot open this item: " + target);
            return;
        }

        if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
            append("Windows file opening is not available for: " + target.getFileName());
            return;
        }

        try {
            Desktop.getDesktop().open(target.toFile());
            append("Opened: " + target.getFileName());
        } catch (IOException | UnsupportedOperationException | SecurityException ex) {
            append("Could not open " + target.getFileName() + ": " + ex.getMessage());
        }
    }

    private void navigateBack() {
        if (navigationIndex <= 0) {
            append("No previous folder.");
            return;
        }
        navigationIndex--;
        currentDir = navigationHistory.get(navigationIndex);
        navigatingHistory = true;
        refreshFiles();
    }

    private void navigateForward() {
        if (navigationIndex < 0 || navigationIndex >= navigationHistory.size() - 1) {
            append("No next folder.");
            return;
        }
        navigationIndex++;
        currentDir = navigationHistory.get(navigationIndex);
        navigatingHistory = true;
        refreshFiles();
    }

    private void refreshFiles() {
        recordDirectoryVisit();
        currentSearchMatches = new ArrayList<>();
        organizeAllResultsActive = false;
        setContextualActionsVisible(false);
        refreshBreadcrumbs();
        tableModel.setRowCount(0);
        fileTablePaths.clear();
        try (Stream<Path> paths = Files.list(currentDir)) {
            paths.sorted(pathComparator()).forEach(path -> {
                fileTablePaths.add(path);
                try {
                    tableModel.addRow(new Object[]{
                            path.getFileName().toString(),
                            modifiedDate(path),
                            Files.isDirectory(path) ? "Folder" : fileType(path),
                            Files.isDirectory(path) ? "" : humanSize(Files.size(path))
                    });
                } catch (IOException ignored) {
                    tableModel.addRow(new Object[]{path.getFileName().toString(), "Unknown", "Unknown", ""});
                }
            });
        } catch (IOException ex) {
            append("Cannot read folder: " + ex.getMessage());
        }
        updateFileSummary();
        updateUndoButtonState();
    }

    private void refreshVisibleResults() {
        if (currentSearchMatches.isEmpty()) {
            refreshFiles();
            return;
        }
        currentSearchMatches.removeIf(path -> !Files.exists(path));
        showPathsInFileTable(currentSearchMatches);
        setContextualActionsVisible(!currentSearchMatches.isEmpty());
        updateFileSummary();
    }

    private void setContextualActionsVisible(boolean visible) {
        if (contextualActionBar != null) {
            contextualActionBar.setVisible(visible);
            contextualActionBar.revalidate();
            contextualActionBar.getParent().revalidate();
        }
    }

    private void recordDirectoryVisit() {
        Path normalized = currentDir.toAbsolutePath().normalize();
        if (navigationHistory.isEmpty()) {
            navigationHistory.add(normalized);
            navigationIndex = 0;
        } else if (!navigatingHistory && !normalized.equals(lastRenderedDirectory)) {
            while (navigationHistory.size() > navigationIndex + 1) {
                navigationHistory.remove(navigationHistory.size() - 1);
            }
            navigationHistory.add(normalized);
            navigationIndex = navigationHistory.size() - 1;
        }
        lastRenderedDirectory = normalized;
        navigatingHistory = false;
    }

    private void updateFileSummary() {
        int folders = 0;
        int files = 0;
        long totalBytes = 0;
        for (int row = 0; row < tableModel.getRowCount(); row++) {
            boolean folder = "Folder".equals(tableModel.getValueAt(row, 2));
            if (folder) {
                folders++;
            } else {
                files++;
                try {
                    Path path = pathForTableModelRow(row);
                    if (Files.isRegularFile(path)) {
                        totalBytes += Files.size(path);
                    }
                } catch (IOException ignored) {
                    // Keep the summary usable when a file disappears while listing.
                }
            }
        }
        fileSummaryLabel.setText(tableModel.getRowCount() + " items  |  " + folders
                + " folders, " + files + " files  |  Total size: " + humanSize(totalBytes));
    }

    private void updateUndoButtonState() {
        if (undoSortButton == null) {
            return;
        }
        int latestMoveCount = 0;
        try {
            List<HistoryBatch> activeBatches = readHistory().stream()
                    .filter(batch -> !batch.undone)
                    .toList();
            if (!activeBatches.isEmpty()) {
                HistoryBatch latest = activeBatches.get(activeBatches.size() - 1);
                latestMoveCount = latest.records.size();
                if (activeBatches.size() > MAX_UNDO_BATCHES) {
                    int firstUndoable = activeBatches.size() - MAX_UNDO_BATCHES;
                    if (activeBatches.size() - 1 < firstUndoable) {
                        latestMoveCount = 0;
                    }
                }
            }
        } catch (IOException ignored) {
            latestMoveCount = 0;
        }
        undoSortButton.setText(latestMoveCount > 0
                ? "Undo last sort (" + latestMoveCount + " files)"
                : "Undo last sort");
        undoSortButton.setEnabled(latestMoveCount > 0);
    }

    private void promptSearch() {
        String searchText = JOptionPane.showInputDialog(this,
                "Search your files here", "Search files", JOptionPane.PLAIN_MESSAGE);
        if (searchText == null || searchText.isBlank()) {
            return;
        }
        searchField.setText(searchText.trim());
        searchField.setForeground(TEXT_DARK);
        try {
            findFromSearchBar();
        } catch (IOException ex) {
            append("Search error: " + ex.getMessage());
        }
    }

    private void findFromSearchBar() throws IOException {
        String searchText = searchField.getText().trim();
        if (searchText.isEmpty() || SEARCH_PLACEHOLDER.equals(searchText)) {
            append("Enter a search word first.");
            return;
        }

        String pattern = "*" + searchText + "*";
        currentSearchMatches = findMatching(pattern, true, true);
        setContextualActionsVisible(!currentSearchMatches.isEmpty());
        showPathsInFileTable(currentSearchMatches);
        append("Search results for \"" + searchText + "\": " + currentSearchMatches.size());
        statusLabel.setText(currentSearchMatches.size() + " files found");
        setOperationDetails("Search results",
                "Found " + currentSearchMatches.size() + " matching file(s).\n\nUse Move or Copy to place these results into Found_files.");
        recordActivity("Search files", currentDir, "Completed",
                "Pattern: " + searchText + "; matches: " + currentSearchMatches.size());
    }

    private void moveOrganizeAllResults() throws IOException {
        transferOrganizeAllResults(false);
    }

    private void copyOrganizeAllResults() throws IOException {
        transferOrganizeAllResults(true);
    }

    private void transferOrganizeAllResults(boolean copy) throws IOException {
        if (currentSearchMatches.isEmpty()) {
            append("No files to organize. Click Organize All Files first.");
            return;
        }

        JFileChooser chooser = new JFileChooser(currentDir.toFile());
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        chooser.setDialogTitle(copy
                ? "Choose destination folder for organized copies"
                : "Choose destination folder for organized files");
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            append((copy ? "Copy" : "Move") + " cancelled. No destination folder selected.");
            return;
        }

        Path destinationRoot = chooser.getSelectedFile().toPath().toAbsolutePath().normalize();
        List<MoveRecord> plan = buildOrganizeAllPlan(destinationRoot);
        if (plan.isEmpty()) {
            append("No readable files are available for organized transfer.");
            return;
        }
        if (!showOrganizeAllPreview(copy, destinationRoot, plan)) {
            append((copy ? "Copy" : "Move") + " cancelled before starting.");
            return;
        }

        if (copy) {
            executeCopyPlan("organize-all-copy", plan, destinationRoot);
        } else {
            executeMovePlan("organize-all-move", plan);
        }
    }

    private List<MoveRecord> buildOrganizeAllPlan(Path destinationRoot) throws IOException {
        Set<Path> usedSources = new HashSet<>();
        Set<Path> reservedDestinations = new HashSet<>();
        List<MoveRecord> plan = new ArrayList<>();
        Map<String, List<Path>> grouped = new LinkedHashMap<>();
        grouped.put("Camera_Photos", new ArrayList<>());
        grouped.put("Camera_Videos", new ArrayList<>());
        grouped.put("Documents", new ArrayList<>());
        grouped.put("My_pdf", new ArrayList<>());
        grouped.put("My_audio", new ArrayList<>());
        grouped.put("My_video", new ArrayList<>());
        grouped.put("All_Photo", new ArrayList<>());
        grouped.put("My_software", new ArrayList<>());
        grouped.put("My_Rar", new ArrayList<>());
        grouped.put("My_txt", new ArrayList<>());
        grouped.put("Other_files", new ArrayList<>());

        for (Path rawSource : currentSearchMatches) {
            Path source = rawSource.toAbsolutePath().normalize();
            if (!Files.isRegularFile(source) || source.startsWith(destinationRoot)) {
                continue;
            }
            grouped.get(categoryFolderFor(source)).add(source);
        }
        for (Map.Entry<String, List<Path>> group : grouped.entrySet()) {
            plan.addAll(buildMovePlan(group.getValue(), destinationRoot.resolve(group.getKey()),
                    usedSources, reservedDestinations));
        }
        return plan;
    }

    private String categoryFolderFor(Path source) {
        String extension = extensionOf(source.getFileName().toString());
        if (isCameraPhoto(source, extension)) return "Camera_Photos";
        if (isCameraVideo(source, extension)) return "Camera_Videos";
        if (Set.of("doc", "docx", "xls", "xlsx", "ppt", "pptx", "csv").contains(extension)) {
            return "Documents";
        }
        if (extension.equals("pdf")) return "My_pdf";
        if (Set.of("mp3", "wav", "flac", "m4a", "aac", "ogg", "wma", "opus").contains(extension)) return "My_audio";
        if (Set.of("mp4", "mov", "avi", "wmv", "mkv", "flv", "mpeg", "mpg", "3gp", "webm", "m4v", "ts").contains(extension)) return "My_video";
        if (Set.of("jpg", "jpeg", "png", "gif", "bmp", "webp", "svg", "tiff", "ico").contains(extension)) return "All_Photo";
        if (Set.of("exe", "msi", "deb", "apk", "iso").contains(extension)) return "My_software";
        if (Set.of("rar", "zip", "7z", "tar", "gz", "bz2").contains(extension)) return "My_Rar";
        if (extension.equals("txt")) return "My_txt";
        return "Other_files";
    }

    private boolean isCameraPhoto(Path source, String extension) {
        if (!Set.of("jpg", "jpeg", "png", "heic", "heif", "webp").contains(extension)) {
            return false;
        }
        String name = source.getFileName().toString().toUpperCase(Locale.ROOT);
        return isInsideDirectoryNamed(source, "DCIM")
                || name.startsWith("IMG")
                || name.startsWith("DSC")
                || name.startsWith("PXL_")
                || name.startsWith("SAMSUNG");
    }

    private boolean isCameraVideo(Path source, String extension) {
        if (!Set.of("mp4", "mov", "avi", "m4v", "3gp", "mpeg", "mpg").contains(extension)) {
            return false;
        }
        String name = source.getFileName().toString().toUpperCase(Locale.ROOT);
        return isInsideDirectoryNamed(source, "DCIM")
                || name.startsWith("VID")
                || name.startsWith("PXL_")
                || name.startsWith("MOV_")
                || name.startsWith("MVIMG");
    }

    private boolean isInsideDirectoryNamed(Path source, String directoryName) {
        for (Path part : source.toAbsolutePath().normalize()) {
            if (directoryName.equalsIgnoreCase(part.toString())) {
                return true;
            }
        }
        return false;
    }

    private boolean showOrganizeAllPreview(boolean copy, Path destinationRoot, List<MoveRecord> plan) {
        DefaultTableModel model = new ReadOnlyTableModel("Category", "From", "To", "Duplicate Handling");
        plan.stream()
                .sorted(Comparator.comparing((MoveRecord record) -> record.destination().getParent().getFileName().toString())
                        .thenComparing(record -> record.source().toString()))
                .limit(1000)
                .forEach(record -> model.addRow(new Object[]{
                        record.destination().getParent().getFileName().toString(),
                        displayTransferPath(record.source()),
                        displayTransferPath(record.destination()),
                        record.source().getFileName().equals(record.destination().getFileName())
                                ? "Original name" : "Renamed safely"
                }));

        Map<String, Long> counts = plan.stream().collect(java.util.stream.Collectors.groupingBy(
                record -> record.destination().getParent().getFileName().toString(),
                LinkedHashMap::new, java.util.stream.Collectors.counting()));
        StringBuilder summary = new StringBuilder("Preview for organized ")
                .append(copy ? "copy" : "move")
                .append("\nDestination root: ").append(destinationRoot)
                .append("\nFiles: ").append(plan.size()).append("\n\nFolders to create:");
        counts.forEach((folder, count) -> summary.append("\n").append(folder).append(": ").append(count).append(" file(s)"));
        summary.append("\n\nNo files will be overwritten.");

        JTable previewTable = new JTable(model);
        previewTable.setAutoCreateRowSorter(true);
        JScrollPane scrollPane = new JScrollPane(previewTable);
        scrollPane.setPreferredSize(new Dimension(980, 390));
        int answer = JOptionPane.showConfirmDialog(this,
                new Object[]{summary.toString(), scrollPane},
                copy ? "Preview organized copy" : "Preview organized move",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        return answer == JOptionPane.OK_OPTION;
    }

    private void moveFoundSearchResults() throws IOException {
        if (currentSearchMatches.isEmpty()) {
            append("No search results to move. Use Search files first.");
            return;
        }

        JFileChooser chooser = new JFileChooser(currentDir.toFile());
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        chooser.setDialogTitle("Choose folder to move search results");
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            append("Move cancelled. No destination folder selected.");
            return;
        }
        Path destinationFolder = chooser.getSelectedFile().toPath().toAbsolutePath().normalize();

        List<Path> existingMatches = currentSearchMatches.stream()
                .filter(Files::isRegularFile)
                .toList();
        List<MoveRecord> plan = buildMovePlan(existingMatches, destinationFolder,
                new HashSet<>(), new HashSet<>());
        if (plan.isEmpty()) {
            append("No files matched for move-search-results.");
            return;
        }
        runMovePlanWithPreview("move-search-results", plan);
        recordActivity("Move search results", currentDir, "Completed",
                "Destination: " + destinationFolder + "; files considered: " + existingMatches.size());
        currentSearchMatches = new ArrayList<>();
        refreshFiles();
    }

    private void executeCopyPlan(String label, List<MoveRecord> plan, Path destinationRoot) throws IOException {
        progressBar.setMinimum(0);
        progressBar.setMaximum(plan.size());
        progressBar.setValue(0);
        progressBar.setString("Copying 0 / " + plan.size());
        statusLabel.setText("Copying...");
        SwingWorker<TransferResult, Integer> worker = new SwingWorker<>() {
            @Override
            protected TransferResult doInBackground() {
                List<MoveRecord> copiedRecords = new ArrayList<>();
                int skipped = 0;
                for (int index = 0; index < plan.size(); index++) {
                    if (stopTransferRequested) {
                        break;
                    }
                    MoveRecord record = plan.get(index);
                    try {
                        if (record.destination().getParent() != null) {
                            Files.createDirectories(record.destination().getParent());
                        }
                        Files.copy(record.source(), record.destination(), StandardCopyOption.COPY_ATTRIBUTES);
                        copiedRecords.add(record);
                    } catch (IOException ex) {
                        skipped++;
                    }
                    publish(index + 1);
                }
                return new TransferResult(copiedRecords, skipped, stopTransferRequested);
            }

            @Override
            protected void process(List<Integer> progress) {
                int current = progress.get(progress.size() - 1);
                progressBar.setValue(current);
                progressBar.setString("Copying " + current + " / " + plan.size());
            }

            @Override
            protected void done() {
                try {
                    TransferResult result = get();
                    saveUndoBatch(label, result.records(), result.skipped(), "copy");
                    recordActivity("Organize All copy", currentDir, result.cancelled() ? "Stopped" : "Completed",
                            "Destination root: " + destinationRoot + "; copied: "
                                    + result.records().size() + "; skipped: " + result.skipped());
                    progressBar.setValue(result.cancelled() ? progressBar.getValue() : plan.size());
                    progressBar.setString(result.cancelled() ? "Stopped" : "Complete");
                    statusLabel.setText(result.cancelled() ? "Stopped" : result.records().size() + " files copied");
                    append((result.cancelled() ? "Organize copy stopped. " : "Organize copy complete. ")
                            + "Copied=" + result.records().size() + ", skipped=" + result.skipped());
                    finishTransfer();
                    if (!result.cancelled()) {
                        showOperationCompletedDialog("Files copied", result.records().size(), result.skipped(),
                                "Organized folders created under:\n" + destinationRoot);
                    }
                    refreshFiles();
                } catch (Exception ex) {
                    finishTransfer();
                    statusLabel.setText("Copy failed");
                    append("Copy error: " + ex.getMessage());
                }
            }
        };
        beginTransfer(worker);
    }

    private void copyFoundSearchResults() throws IOException {
        if (currentSearchMatches.isEmpty()) {
            append("No search results to copy. Use Search files first.");
            return;
        }

        JFileChooser chooser = new JFileChooser(currentDir.toFile());
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        chooser.setDialogTitle("Choose folder to copy search results");
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            append("Copy cancelled. No destination folder selected.");
            return;
        }
        Path destinationFolder = chooser.getSelectedFile().toPath().toAbsolutePath().normalize();

        List<Path> existingMatches = currentSearchMatches.stream()
                .filter(Files::isRegularFile)
                .toList();
        List<MoveRecord> plan = buildMovePlan(existingMatches, destinationFolder,
                new HashSet<>(), new HashSet<>());
        if (plan.isEmpty()) {
            append("No files matched for copy-search-results.");
            return;
        }
        if (!showMovePreview("copy-search-results", plan)) {
            append("Copy cancelled before copying files.");
            return;
        }

        progressBar.setMinimum(0);
        progressBar.setMaximum(plan.size());
        progressBar.setValue(0);
        progressBar.setString("Copying 0 / " + plan.size());
        statusLabel.setText("Copying...");
        SwingWorker<TransferResult, Integer> worker = new SwingWorker<>() {
            @Override
            protected TransferResult doInBackground() {
                List<MoveRecord> copiedRecords = new ArrayList<>();
                int skipped = 0;
                for (int index = 0; index < plan.size(); index++) {
                    if (stopTransferRequested) {
                        break;
                    }
                    MoveRecord record = plan.get(index);
                    try {
                        if (record.destination().getParent() != null) {
                            Files.createDirectories(record.destination().getParent());
                        }
                        Files.copy(record.source(), record.destination());
                        copiedRecords.add(record);
                    } catch (IOException ex) {
                        skipped++;
                    }
                    publish(index + 1);
                }
                return new TransferResult(copiedRecords, skipped, stopTransferRequested);
            }

            @Override
            protected void process(List<Integer> progress) {
                int current = progress.get(progress.size() - 1);
                progressBar.setValue(current);
                progressBar.setString("Copying " + current + " / " + plan.size());
            }

            @Override
            protected void done() {
                try {
                    TransferResult result = get();
                    saveUndoBatch("copy-search-results", result.records(), result.skipped(), "copy");
                    recordActivity("Copy search results", currentDir, "Completed",
                            "Destination: " + destinationFolder + "; copied: "
                                    + result.records().size() + "; skipped: " + result.skipped());
                    progressBar.setValue(result.cancelled() ? progressBar.getValue() : plan.size());
                    progressBar.setString(result.cancelled() ? "Stopped" : "Complete");
                    statusLabel.setText(result.cancelled()
                            ? "Stopped"
                            : result.records().size() + " files copied");
                    append((result.cancelled() ? "Copy stopped. " : "Copy complete. ")
                            + "Copied=" + result.records().size() + ", skipped=" + result.skipped());
                    finishTransfer();
                    if (!result.cancelled()) {
                        showOperationCompletedDialog("Files copied", result.records().size(), result.skipped(),
                                "Destination:\n" + destinationFolder);
                    }
                    currentSearchMatches = new ArrayList<>();
                    refreshFiles();
                } catch (Exception ex) {
                    finishTransfer();
                    statusLabel.setText("Copy failed");
                    append("Copy error: " + ex.getMessage());
                }
            }
        };
        beginTransfer(worker);
    }

    private void undoLastSearchAction() throws IOException {
        List<HistoryBatch> batches = readHistory();
        HistoryBatch target = null;
        for (int i = batches.size() - 1; i >= 0; i--) {
            HistoryBatch candidate = batches.get(i);
            if (!candidate.undone
                    && (candidate.label.equals("move-search-results")
                    || candidate.label.equals("copy-search-results"))) {
                target = candidate;
                break;
            }
        }

        if (target == null) {
            append("No undoable search Move or Copy action found.");
            return;
        }

        String action = target.kind.equals("copy") ? "copy" : "move";
        int answer = showBatchDetailsDialog(target, true);
        if (answer != JOptionPane.YES_OPTION) {
            append("Undo search action cancelled.");
            return;
        }

        int restored = 0;
        int skipped = 0;
        for (int i = target.records.size() - 1; i >= 0; i--) {
            MoveRecord record = target.records.get(i);
            if (target.kind.equals("copy")) {
                if (!Files.exists(record.destination())) {
                    append("Skipped missing copied file: " + record.destination());
                    skipped++;
                } else if (!Files.exists(record.source())) {
                    append("Skipped copy undo because original is missing: " + record.source());
                    skipped++;
                } else {
                    Files.delete(record.destination());
                    restored++;
                }
            } else if (!Files.exists(record.destination())) {
                append("Skipped missing moved file: " + record.destination());
                skipped++;
            } else if (Files.exists(record.source())) {
                append("Skipped because original path already exists: " + record.source());
                skipped++;
            } else {
                if (record.source().getParent() != null) {
                    Files.createDirectories(record.source().getParent());
                }
                Files.move(record.destination(), record.source());
                restored++;
            }
        }

        int removedFolders = removeEmptyOperationFolders(target, false);

        appendUndoEvent(target, restored, skipped);
        recordActivity("Undo search action", currentDir, "Completed",
                "Action: " + action + "; restored: " + restored + "; skipped: " + skipped
                        + "; empty folders removed: " + removedFolders);
        append("Search undo complete. Restored=" + restored + ", skipped=" + skipped
                + ", empty folders removed=" + removedFolders);
        statusLabel.setText(restored + " files restored");
        showOperationCompletedDialog("Undo completed", restored, skipped,
                removedFolders + " empty operation folder(s) removed.");
        currentSearchMatches = new ArrayList<>();
        refreshFiles();
    }

    private void appendUndoEvent(HistoryBatch batch, int restored, int skipped) throws IOException {
        Path logFile = historyLogFile();
        Files.writeString(logFile,
                "UNDO\t" + batch.id + "\t" + System.currentTimeMillis()
                        + "\t" + restored + "\t" + skipped + System.lineSeparator(),
                StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    private int removeEmptyOperationFolders(HistoryBatch batch, boolean includeSortFolders) {
        Set<Path> candidates = new HashSet<>();
        for (MoveRecord record : batch.records) {
            Path parent = record.destination().toAbsolutePath().normalize().getParent();
            if (parent != null && isOperationFolder(parent.getFileName().toString(), includeSortFolders)) {
                candidates.add(parent);
            }
        }

        int removed = 0;
        for (Path folder : candidates) {
            try (Stream<Path> children = Files.list(folder)) {
                if (Files.isDirectory(folder) && children.findAny().isEmpty()) {
                    Files.deleteIfExists(folder);
                    removed++;
                }
            } catch (IOException ex) {
                append("Kept folder " + folder + ": " + ex.getMessage());
            }
        }
        return removed;
    }

    private boolean isOperationFolder(String folderName, boolean includeSortFolders) {
        if ("Found_files".equals(folderName)) {
            return true;
        }
        if (!includeSortFolders) {
            return false;
        }
        return Set.of("CAMERA_PHOTO", "CAMERA_VEDIOS", "Camera_Photos", "Camera_Videos", "Documents",
                "My_audio", "My_video", "All_Photo", "My_pdf", "My_software", "My_Rar", "My_txt",
                "Other_files", "Duplicate_Review", "Duplicate_Trash", "kolkata_PHOTO").contains(folderName);
    }

    private void showPathsInFileTable(List<Path> paths) {
        tableModel.setRowCount(0);
        fileTablePaths.clear();
        paths.stream()
                .sorted(pathComparator())
                .forEach(path -> {
                    fileTablePaths.add(path.toAbsolutePath().normalize());
                    try {
                        tableModel.addRow(new Object[]{
                                displaySearchResultName(path),
                                modifiedDate(path),
                                Files.isDirectory(path) ? "Folder" : fileType(path),
                                Files.isDirectory(path) ? "" : humanSize(Files.size(path))
                        });
                    } catch (IOException ex) {
                        tableModel.addRow(new Object[]{displaySearchResultName(path), "Unknown", "Unknown", ""});
                    }
                });
        updateFileSummary();
    }

    private String displaySearchResultName(Path path) {
        Path normalized = path.toAbsolutePath().normalize();
        String name = normalized.getFileName() == null ? normalized.toString() : normalized.getFileName().toString();
        Path parent = normalized.getParent();
        String location = "Current folder";
        if (parent != null) {
            try {
                Path relativeParent = currentDir.toAbsolutePath().normalize().relativize(parent);
                if (!relativeParent.toString().isBlank() && !relativeParent.toString().equals(".")) {
                    location = relativeParent.toString();
                }
            } catch (IllegalArgumentException ignored) {
                location = parent.toString();
            }
        }
        return name + "  |  " + location;
    }

    private Path pathForTableModelRow(int modelRow) {
        if (modelRow >= 0 && modelRow < fileTablePaths.size()) {
            return fileTablePaths.get(modelRow);
        }
        return currentDir.resolve(tableModel.getValueAt(modelRow, 0).toString()).normalize();
    }

    private Path resolve(String input) {
        Path path = Paths.get(input.replace("~", System.getProperty("user.home")));
        if (!path.isAbsolute()) {
            path = currentDir.resolve(path);
        }
        return path.toAbsolutePath().normalize();
    }

    private List<Path> findMatchingFiles(String... patterns) throws IOException {
        List<Path> matches = new ArrayList<>();
        for (String pattern : patterns) {
            matches.addAll(findMatching(pattern, true, true));
        }
        return matches.stream().distinct().sorted(pathComparator()).toList();
    }

    private List<Path> findSortableByExtensions(String... extensions) throws IOException {
        return findByExtensions(true, extensions);
    }

    private List<Path> findByExtensions(boolean skipManagedFolders, String... extensions) throws IOException {
        List<String> normalized = Arrays.stream(extensions)
                .map(extension -> extension.replaceFirst("^\\.", "").toLowerCase(Locale.ROOT))
                .toList();
        return collectReadablePaths(currentDir, Integer.MAX_VALUE, skipManagedFolders).stream()
                .filter(Files::isRegularFile)
                .filter(path -> {
                    String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
                    return normalized.stream().anyMatch(extension -> name.endsWith("." + extension));
                })
                .sorted(pathComparator())
                .toList();
    }

    private List<Path> findMatching(String pattern, boolean ignoreCase, boolean filesOnly) throws IOException {
        String regex = wildcardToRegex(pattern);
        return collectReadablePaths(currentDir, Integer.MAX_VALUE, true).stream()
                .filter(path -> path.getFileName() != null)
                .filter(path -> !filesOnly || Files.isRegularFile(path))
                .filter(path -> {
                    String name = path.getFileName().toString();
                    String value = ignoreCase ? name.toLowerCase(Locale.ROOT) : name;
                    String expected = ignoreCase ? regex.toLowerCase(Locale.ROOT) : regex;
                    return value.matches(expected);
                })
                .sorted(pathComparator())
                .toList();
    }

    private List<Path> collectReadablePaths(Path root, int maxDepth, boolean skipManagedFolders) throws IOException {
        List<Path> paths = new ArrayList<>();
        Files.walkFileTree(root, new HashSet<>(), maxDepth, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes) {
                if (!directory.equals(root) && skipManagedFolders && isInsideManagedFolder(directory)) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                paths.add(directory);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                paths.add(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path path, IOException exception) {
                append("Skipped unreadable path: " + path);
                return FileVisitResult.CONTINUE;
            }
        });
        return paths;
    }

    private void saveUndoBatch(String label, List<MoveRecord> records, int skipped, String kind) throws IOException {
        if (records.isEmpty()) {
            append("Undo history not changed because no files were moved.");
            return;
        }

        String batchId = UUID.randomUUID().toString();
        List<String> lines = new ArrayList<>();
        String destinations = records.stream()
                .map(record -> record.destination().getParent().toString())
                .distinct()
                .sorted()
                .reduce((left, right) -> left + " | " + right)
                .orElse("");
        lines.add("BATCH\t" + batchId + "\t" + encode(label) + "\t" + System.currentTimeMillis()
                + "\t" + encode(currentDir.toString()) + "\t" + records.size()
                + "\t" + skipped + "\t" + encode(destinations) + "\t" + kind);
        for (MoveRecord record : records) {
            lines.add("MOVE\t" + batchId + "\t" + encode(record.source().toString()) + "\t" + encode(record.destination().toString()));
        }
        Path logFile = historyLogFile();
        Files.createDirectories(logFile.getParent());
        Files.write(logFile, lines, StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        append("Undo saved for moved files: " + records.size());
    }

    private Path historyLogFile() {
        String localAppData = System.getenv("LOCALAPPDATA");
        Path base = localAppData == null || localAppData.isBlank()
                ? Paths.get(System.getProperty("user.home"), ".oneclick-file-sorter")
                : Paths.get(localAppData, "OneClickFileSorter");
        return base.resolve("history.tsv").toAbsolutePath().normalize();
    }

    private Path activityLogFile() {
        return historyLogFile().resolveSibling("activity.tsv");
    }

    private void recordActivity(String operation, Path folder, String status, String details) {
        try {
            Path logFile = activityLogFile();
            Files.createDirectories(logFile.getParent());
            String line = "ACTIVITY\t" + System.currentTimeMillis()
                    + "\t" + encode(operation)
                    + "\t" + encode(folder.toAbsolutePath().normalize().toString())
                    + "\t" + encode(status)
                    + "\t" + encode(details) + System.lineSeparator();
            Files.writeString(logFile, line, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException ignored) {
            // History must never interrupt a file operation.
        }
    }

    private Path legacyUndoLogFile() {
        return currentDir.resolve(".linux_command_file_manager_undo.log").toAbsolutePath().normalize();
    }

    private void migrateLegacyUndoLog() throws IOException {
        Path legacy = legacyUndoLogFile();
        if (!Files.exists(legacy)) {
            return;
        }
        Path central = historyLogFile();
        Files.createDirectories(central.getParent());
        Set<String> knownBatchIds = new HashSet<>();
        if (Files.exists(central)) {
            for (String line : Files.readAllLines(central, StandardCharsets.UTF_8)) {
                String[] parts = line.split("\t");
                if (parts.length >= 2 && parts[0].equals("BATCH")) {
                    knownBatchIds.add(parts[1]);
                }
            }
        }
        List<String> importLines = new ArrayList<>();
        String currentBatchId = null;
        boolean importBatch = false;
        for (String line : Files.readAllLines(legacy, StandardCharsets.UTF_8)) {
            String[] parts = line.split("\t");
            if (parts.length >= 2 && parts[0].equals("BATCH")) {
                currentBatchId = parts[1];
                importBatch = !knownBatchIds.contains(currentBatchId);
            }
            if (importBatch && currentBatchId != null) {
                importLines.add(line);
            }
        }
        if (!importLines.isEmpty()) {
            Files.write(central, importLines, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            append("Imported legacy undo history from " + currentDir);
        }
    }

    private List<HistoryBatch> readHistory() throws IOException {
        migrateLegacyUndoLog();
        Path logFile = historyLogFile();
        if (!Files.exists(logFile)) {
            return new ArrayList<>();
        }
        Map<String, HistoryBatch> batches = new LinkedHashMap<>();
        for (String line : Files.readAllLines(logFile, StandardCharsets.UTF_8)) {
            String[] parts = line.split("\t");
            if (parts.length >= 4 && parts[0].equals("BATCH")) {
                String sourceFolder = parts.length >= 5 ? decode(parts[4]) : "Unknown";
                int moved = parts.length >= 6 ? parseInt(parts[5]) : 0;
                int skipped = parts.length >= 7 ? parseInt(parts[6]) : 0;
                String destinations = parts.length >= 8 ? decode(parts[7]) : "Unknown";
                String kind = parts.length >= 9 ? parts[8] : "move";
                batches.put(parts[1], new HistoryBatch(parts[1], decode(parts[2]),
                        parseLong(parts[3]), sourceFolder, moved, skipped, destinations, kind));
            } else if (parts.length >= 4 && parts[0].equals("MOVE")) {
                HistoryBatch batch = batches.get(parts[1]);
                if (batch != null) {
                    batch.records.add(new MoveRecord(Paths.get(decode(parts[2])), Paths.get(decode(parts[3]))));
                }
            } else if (parts.length >= 2 && parts[0].equals("UNDO")) {
                HistoryBatch batch = batches.get(parts[1]);
                if (batch != null) {
                    batch.undone = true;
                    batch.undoTime = parts.length >= 3 ? parseLong(parts[2]) : 0L;
                    batch.undoRestored = parts.length >= 4 ? parseInt(parts[3]) : 0;
                    batch.undoSkipped = parts.length >= 5 ? parseInt(parts[4]) : 0;
                }
            }
        }
        return new ArrayList<>(batches.values());
    }

    private int parseInt(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    private long parseLong(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException ex) {
            return 0L;
        }
    }

    private String encode(String value) {
        return Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    private String decode(String value) {
        return new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8);
    }

    private Path uniqueDestination(Path destination) {
        return uniqueDestination(destination, Set.of());
    }

    private Path uniqueDestination(Path destination, Set<Path> reservedDestinations) {
        if (!Files.exists(destination)) {
            Path normalized = destination.toAbsolutePath().normalize();
            if (!reservedDestinations.contains(normalized)) {
                return destination;
            }
        }

        String fileName = destination.getFileName().toString();
        String base = fileName;
        String extension = "";
        int dot = fileName.lastIndexOf('.');
        if (dot > 0) {
            base = fileName.substring(0, dot);
            extension = fileName.substring(dot);
        }

        Path parent = destination.getParent();
        int counter = 1;
        Path candidate;
        do {
            candidate = parent.resolve(base + "_" + counter + extension);
            counter++;
        } while (Files.exists(candidate) || reservedDestinations.contains(candidate.toAbsolutePath().normalize()));
        return candidate;
    }

    private boolean isInsideManagedFolder(Path path) {
        String[] folders = {
                "CAMERA_PHOTO", "CAMERA_VEDIOS", "Camera_Photos", "Camera_Videos", "Documents",
                "My_audio", "My_video", "All_Photo", "My_pdf", "My_software", "My_Rar", "My_txt",
                "Other_files", "Duplicate_Review", "Duplicate_Trash", "kolkata_PHOTO"
        };
        Path absolute = path.toAbsolutePath().normalize();
        for (String folder : folders) {
            if (absolute.startsWith(currentDir.resolve(folder).toAbsolutePath().normalize())) {
                return true;
            }
        }
        return false;
    }

    private void printMatches(List<Path> matches) {
        if (matches.isEmpty()) {
            append("No matches found.");
            return;
        }
        matches.stream()
                .limit(500)
                .forEach(path -> append(currentDir.relativize(path).toString()));
        if (matches.size() > 500) {
            append("Showing first 500 matches out of " + matches.size() + ".");
        } else {
            append("Matches found: " + matches.size());
        }
    }

    private String wildcardToRegex(String pattern) {
        StringBuilder regex = new StringBuilder();
        for (int i = 0; i < pattern.length(); i++) {
            char ch = pattern.charAt(i);
            switch (ch) {
                case '*' -> regex.append(".*");
                case '?' -> regex.append('.');
                case '.', '(', ')', '[', ']', '$', '^', '{', '}', '+', '|', '\\' -> regex.append('\\').append(ch);
                default -> regex.append(ch);
            }
        }
        return regex.toString();
    }

    private void copyDirectory(Path source, Path destination) throws IOException {
        if (Files.isDirectory(destination)) {
            destination = destination.resolve(source.getFileName());
        }
        Files.walkFileTree(source, new CopyDirectoryVisitor(source, destination));
    }

    private String formatPath(Path path) throws IOException {
        String type = Files.isDirectory(path) ? "d" : "-";
        return String.format("%s  %10s  %s",
                type,
                Files.isDirectory(path) ? "" : humanSize(Files.size(path)),
                path.getFileName());
    }

    private Comparator<Path> pathComparator() {
        return Comparator
                .comparing((Path path) -> !Files.isDirectory(path))
                .thenComparing(path -> path.getFileName().toString().toLowerCase(Locale.ROOT));
    }

    private String humanSize(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        String[] units = {"KB", "MB", "GB", "TB"};
        double size = bytes;
        int unit = -1;
        do {
            size /= 1024;
            unit++;
        } while (size >= 1024 && unit < units.length - 1);
        return new DecimalFormat("#,##0.#").format(size) + " " + units[unit];
    }

    private int compareFileSizes(String left, String right) {
        return Double.compare(sizeInBytes(left), sizeInBytes(right));
    }

    private int compareFileTypes(String left, String right) {
        boolean leftFolder = "Folder".equalsIgnoreCase(left);
        boolean rightFolder = "Folder".equalsIgnoreCase(right);
        if (leftFolder != rightFolder) {
            return leftFolder ? -1 : 1;
        }
        return left.compareToIgnoreCase(right);
    }

    private double sizeInBytes(String value) {
        if (value == null || value.isBlank() || "--".equals(value)) {
            return -1;
        }
        String normalized = value.trim().replace(",", "").toUpperCase(Locale.ROOT);
        String number = normalized.replaceAll("[^0-9.].*$", "");
        try {
            double amount = Double.parseDouble(number);
            if (normalized.endsWith("TB")) return amount * 1024 * 1024 * 1024 * 1024;
            if (normalized.endsWith("GB")) return amount * 1024 * 1024 * 1024;
            if (normalized.endsWith("MB")) return amount * 1024 * 1024;
            if (normalized.endsWith("KB")) return amount * 1024;
            return amount;
        } catch (NumberFormatException ex) {
            return -1;
        }
    }

    private String fileType(Path path) {
        String name = path.getFileName().toString();
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) {
            return "File";
        }
        return name.substring(dot + 1).toUpperCase(Locale.ROOT);
    }

    private String extensionOf(String name) {
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) {
            return "";
        }
        return name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private String modifiedDate(Path path) throws IOException {
        return dateFormatter.format(Files.getLastModifiedTime(path).toInstant().atZone(ZoneId.systemDefault()));
    }

    private List<String> splitCommand(String commandLine) {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;

        for (int i = 0; i < commandLine.length(); i++) {
            char ch = commandLine.charAt(i);
            if (ch == '"') {
                inQuotes = !inQuotes;
            } else if (Character.isWhitespace(ch) && !inQuotes) {
                if (!current.isEmpty()) {
                    tokens.add(current.toString());
                    current.setLength(0);
                }
            } else {
                current.append(ch);
            }
        }
        if (!current.isEmpty()) {
            tokens.add(current.toString());
        }
        if (tokens.isEmpty()) {
            tokens.add("");
        }
        return tokens;
    }

    private void requireArgs(List<String> args, int count, String usage) {
        if (args.size() < count) {
            throw new IllegalArgumentException("Usage: " + usage);
        }
    }

    private void printHelp() {
        append("""
                Supported Linux-style commands:
                  pwd                       Show current folder
                  ls [folder]                List files
                  cd <folder>                Change folder
                  mkdir <folder>             Create folder
                  touch <file>               Create file or update timestamp
                  cp <source> <destination>  Copy file or folder
                  mv <source> <destination>  Move or rename file/folder
                  rm <file-or-directory>     Delete after confirmation
                  cat <file>                 Show small text file content
                  find <name-text>           Search below current folder
                  sort-camera-photos         Move IMG/DSC jpg/jpeg files to CAMERA_PHOTO
                  sort-camera-videos         Move VID mp4/MPEG-4 files to CAMERA_VEDIOS
                  sort-all                   Move audio/video/photo/pdf/exe/rar/txt into folders
                  final-sort                 Camera sort first, then all other file types
                  sort-date <yyyymmdd> [dir] Move IMG_date photos, default dir kolkata_PHOTO
                  undo-last-sort             Move files back to their exact pre-sort paths
                  delete-empty-folders       Delete all empty folders below current folder
                  search-name <pattern>      Search by exact case wildcard pattern
                  search-iname <pattern>     Search by case-insensitive wildcard pattern
                  search-ext <extension>     Search files by extension, like txt or *.txt
                  copy-name <pattern> <dir>  Copy files matching name pattern into a folder
                  clear                      Clear output
                  help                       Show this help

                Tip: Use quotes around names with spaces, like mkdir "My Folder".
                Example: search-iname "*shreya*"
                Example: sort-date 20221016 kolkata_PHOTO
                """);
    }

    private void append(String text) {
        outputArea.append(text + System.lineSeparator());
        outputArea.setCaretPosition(outputArea.getDocument().getLength());
    }

    private static class HistoryBatch {
        private final String id;
        private final String label;
        private final long time;
        private final String sourceFolder;
        private final int moved;
        private final int skipped;
        private final String destinations;
        private final String kind;
        private final List<MoveRecord> records = new ArrayList<>();
        private boolean undone;
        private long undoTime;
        private int undoRestored;
        private int undoSkipped;

        private HistoryBatch(String id, String label, long time, String sourceFolder,
                             int moved, int skipped, String destinations, String kind) {
            this.id = id;
            this.label = label;
            this.time = time;
            this.sourceFolder = sourceFolder;
            this.moved = moved;
            this.skipped = skipped;
            this.destinations = destinations;
            this.kind = kind;
        }
    }

}

class ReadOnlyTableModel extends DefaultTableModel {
    ReadOnlyTableModel(String... columnNames) {
        super(columnNames, 0);
    }

    @Override
    public boolean isCellEditable(int row, int column) {
        return false;
    }
}

class OpenDirectoryMouseListener extends MouseAdapter {
    private final FileManagerApp app;

    OpenDirectoryMouseListener(FileManagerApp app) {
        this.app = app;
    }

    @Override
    public void mouseClicked(MouseEvent e) {
        if (e.getClickCount() == 2) {
            app.openSelectedItem();
        }
    }
}

class FileContextMouseListener extends MouseAdapter {
    private final FileManagerApp app;

    FileContextMouseListener(FileManagerApp app) {
        this.app = app;
    }

    @Override
    public void mousePressed(MouseEvent e) {
        showIfPopup(e);
    }

    @Override
    public void mouseReleased(MouseEvent e) {
        showIfPopup(e);
    }

    private void showIfPopup(MouseEvent e) {
        if (e.isPopupTrigger()) {
            app.showFileContextMenu(e);
        }
    }
}

class WindowResizeHandler extends MouseAdapter {
    private static final int EDGE = 8;
    private final JFrame window;
    private Point startMouse;
    private Rectangle startBounds;
    private int resizeDirection;

    WindowResizeHandler(JFrame window) {
        this.window = window;
    }

    @Override
    public void mouseMoved(MouseEvent event) {
        if (window.getExtendedState() == Frame.ICONIFIED) {
            return;
        }
        window.setCursor(Cursor.getPredefinedCursor(cursorFor(directionAt(event.getLocationOnScreen()))));
    }

    @Override
    public void mousePressed(MouseEvent event) {
        if (window.getExtendedState() == Frame.MAXIMIZED_BOTH) {
            return;
        }
        resizeDirection = directionAt(event.getLocationOnScreen());
        if (resizeDirection != 0) {
            startMouse = event.getLocationOnScreen();
            startBounds = window.getBounds();
        }
    }

    @Override
    public void mouseDragged(MouseEvent event) {
        if (resizeDirection == 0 || startMouse == null || startBounds == null) {
            return;
        }

        Point currentMouse = event.getLocationOnScreen();
        int dx = currentMouse.x - startMouse.x;
        int dy = currentMouse.y - startMouse.y;
        int minWidth = window.getMinimumSize().width;
        int minHeight = window.getMinimumSize().height;
        int x = startBounds.x;
        int y = startBounds.y;
        int width = startBounds.width;
        int height = startBounds.height;

        if ((resizeDirection & 1) != 0) {
            x = Math.min(startBounds.x + dx, startBounds.x + startBounds.width - minWidth);
            width = startBounds.width - (x - startBounds.x);
        }
        if ((resizeDirection & 2) != 0) {
            width = Math.max(minWidth, startBounds.width + dx);
        }
        if ((resizeDirection & 4) != 0) {
            y = Math.min(startBounds.y + dy, startBounds.y + startBounds.height - minHeight);
            height = startBounds.height - (y - startBounds.y);
        }
        if ((resizeDirection & 8) != 0) {
            height = Math.max(minHeight, startBounds.height + dy);
        }
        window.setBounds(x, y, width, height);
    }

    @Override
    public void mouseReleased(MouseEvent event) {
        resizeDirection = 0;
        startMouse = null;
        startBounds = null;
    }

    private int directionAt(Point screenPoint) {
        Rectangle bounds = window.getBounds();
        boolean left = screenPoint.x >= bounds.x && screenPoint.x <= bounds.x + EDGE;
        boolean right = screenPoint.x >= bounds.x + bounds.width - EDGE && screenPoint.x <= bounds.x + bounds.width;
        boolean top = screenPoint.y >= bounds.y && screenPoint.y <= bounds.y + EDGE;
        boolean bottom = screenPoint.y >= bounds.y + bounds.height - EDGE && screenPoint.y <= bounds.y + bounds.height;
        return (left ? 1 : 0) | (right ? 2 : 0) | (top ? 4 : 0) | (bottom ? 8 : 0);
    }

    private int cursorFor(int direction) {
        return switch (direction) {
            case 1, 2 -> Cursor.E_RESIZE_CURSOR;
            case 4, 8 -> Cursor.N_RESIZE_CURSOR;
            case 5, 10 -> Cursor.NW_RESIZE_CURSOR;
            case 6, 9 -> Cursor.NE_RESIZE_CURSOR;
            default -> Cursor.DEFAULT_CURSOR;
        };
    }
}

class CopyDirectoryVisitor extends SimpleFileVisitor<Path> {
    private final Path source;
    private final Path destination;

    CopyDirectoryVisitor(Path source, Path destination) {
        this.source = source;
        this.destination = destination;
    }

    @Override
    public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
        Files.createDirectories(destination.resolve(source.relativize(dir)));
        return FileVisitResult.CONTINUE;
    }

    @Override
    public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
        Files.copy(file, destination.resolve(source.relativize(file)), StandardCopyOption.REPLACE_EXISTING);
        return FileVisitResult.CONTINUE;
    }
}

record MoveRecord(Path source, Path destination) {
}

record TransferResult(List<MoveRecord> records, int skipped, boolean cancelled) {
}

record DuplicateGroup(long size, String hash, List<Path> files) {
}

record RecycleResult(int sent, int failed) {
}

@FunctionalInterface
interface SortAction {
    void run() throws IOException;
}
