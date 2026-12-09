package com.wastes.launcher;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Properties;
import javax.swing.BorderFactory;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.filechooser.FileNameExtensionFilter;

/**
 * Wastes Launcher: окно, которое за пару кликов ставит Fabric, Fabric API и мод Wastes Visuals,
 * а потом открывает официальный лаунчер Minecraft. Вход в аккаунт делается в официальном лаунчере.
 */
public final class Main extends JFrame implements Installer.Log {

    private static final Path SETTINGS = Paths.get(System.getProperty("user.home"), ".wastes-launcher.properties");
    private static final Color[] ACCENTS = {
            new Color(0xA855F7), new Color(0xE0383E), new Color(0x36C5D6), new Color(0x55C24A), new Color(0xF28C28)};

    private final Installer installer = new Installer();
    private final Properties props = new Properties();

    private final JTextField mcDirField = new JTextField();
    private final JTextField versionField = new JTextField("1.21.11");
    private final JTextField modField = new JTextField();
    private final JTextArea logArea = new JTextArea();
    private final JProgressBar progress = new JProgressBar(0, 1000);
    private final JLabel[] status = new JLabel[4];
    private final Ui.FlatButton[] stepButtons = new Ui.FlatButton[4];
    private Ui.FlatButton allButton;
    private volatile boolean busy;

    public static void main(String[] args) {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) { }
        SwingUtilities.invokeLater(() -> new Main().setVisible(true));
    }

    private Main() {
        super("Wastes Launcher");
        loadSettings();
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        getContentPane().setBackground(Ui.BG);
        setLayout(new BorderLayout(0, 0));
        add(buildHeader(), BorderLayout.NORTH);
        add(buildBody(), BorderLayout.CENTER);
        add(buildFooter(), BorderLayout.SOUTH);
        setMinimumSize(new Dimension(820, 640));
        setSize(860, 700);
        setLocationRelativeTo(null);
        refreshStatus();
    }

    // ---------- Построение окна ----------

    private JPanel buildHeader() {
        JPanel p = new JPanel(new BorderLayout());
        p.setBackground(Ui.BG);
        p.setBorder(BorderFactory.createEmptyBorder(18, 22, 8, 22));

        JPanel titles = new JPanel();
        titles.setOpaque(false);
        titles.setLayout(new javax.swing.BoxLayout(titles, javax.swing.BoxLayout.Y_AXIS));
        JLabel title = new JLabel("Wastes Launcher");
        title.setForeground(Ui.TEXT);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 26f));
        JLabel sub = new JLabel("Ставит Fabric, Fabric API и мод Wastes Visuals. Играть: через официальный лаунчер Minecraft.");
        sub.setForeground(Ui.MUTED);
        titles.add(title);
        titles.add(sub);
        p.add(titles, BorderLayout.WEST);

        JPanel swatches = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 8));
        swatches.setOpaque(false);
        for (Color c : ACCENTS) swatches.add(new Ui.Swatch(c, () -> {
            props.setProperty("accent", Integer.toString(Ui.accent.getRGB()));
            saveSettings();
            getContentPane().repaint();
            repaintAll(this);
        }));
        p.add(swatches, BorderLayout.EAST);
        return p;
    }

    private JPanel buildBody() {
        JPanel body = new JPanel(new GridBagLayout());
        body.setBackground(Ui.BG);
        body.setBorder(BorderFactory.createEmptyBorder(6, 22, 6, 22));
        GridBagConstraints gc = new GridBagConstraints();
        gc.fill = GridBagConstraints.BOTH;
        gc.weightx = 1;
        gc.gridx = 0;
        gc.insets = new Insets(6, 0, 6, 0);

        // Настройки
        Ui.Card settings = new Ui.Card(18);
        settings.setLayout(new GridBagLayout());
        settings.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));
        addRow(settings, 0, "Папка Minecraft", mcDirField, pickButton("Выбрать...", true));
        addRow(settings, 1, "Версия Minecraft", versionField, null);
        addRow(settings, 2, "Файл мода (.jar)", modField, pickButton("Выбрать jar...", false));
        gc.gridy = 0;
        body.add(settings, gc);

        // Шаги
        Ui.Card steps = new Ui.Card(18);
        steps.setLayout(new GridBagLayout());
        steps.setBorder(BorderFactory.createEmptyBorder(10, 16, 10, 16));
        String[] names = {"1. Fabric Loader", "2. Fabric API", "3. Мод Wastes Visuals", "4. Лаунчер Minecraft"};
        String[] buttons = {"Установить", "Установить", "Установить", "Открыть"};
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            GridBagConstraints c = new GridBagConstraints();
            c.gridy = i;
            c.insets = new Insets(6, 0, 6, 10);
            c.anchor = GridBagConstraints.WEST;
            JLabel name = new JLabel(names[i]);
            name.setForeground(Ui.TEXT);
            name.setFont(name.getFont().deriveFont(Font.BOLD, 14f));
            c.gridx = 0;
            c.weightx = 0.5;
            steps.add(name, c);
            status[i] = new JLabel("");
            status[i].setForeground(Ui.MUTED);
            c.gridx = 1;
            c.weightx = 1;
            steps.add(status[i], c);
            stepButtons[i] = new Ui.FlatButton(buttons[i], false);
            stepButtons[i].addActionListener(e -> runStep(idx));
            c.gridx = 2;
            c.weightx = 0;
            steps.add(stepButtons[i], c);
        }
        gc.gridy = 1;
        body.add(steps, gc);

        // Журнал
        Ui.Card logCard = new Ui.Card(18);
        logCard.setLayout(new BorderLayout());
        logCard.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        logArea.setEditable(false);
        logArea.setBackground(Ui.CARD);
        logArea.setForeground(new Color(0xCFCFD8));
        logArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        logArea.setLineWrap(true);
        JScrollPane sp = new JScrollPane(logArea);
        sp.setBorder(BorderFactory.createEmptyBorder());
        sp.getViewport().setBackground(Ui.CARD);
        logCard.add(sp, BorderLayout.CENTER);
        gc.gridy = 2;
        gc.weighty = 1;
        body.add(logCard, gc);
        return body;
    }

    private JPanel buildFooter() {
        JPanel p = new JPanel(new BorderLayout(14, 0));
        p.setBackground(Ui.BG);
        p.setBorder(BorderFactory.createEmptyBorder(8, 22, 18, 22));
        progress.setStringPainted(false);
        progress.setBorderPainted(false);
        progress.setBackground(Ui.CARD);
        p.add(progress, BorderLayout.CENTER);
        allButton = new Ui.FlatButton("Установить всё и открыть лаунчер", true);
        allButton.addActionListener(e -> runAll());
        p.add(allButton, BorderLayout.EAST);
        return p;
    }

    private void addRow(JPanel card, int row, String label, JTextField field, Ui.FlatButton button) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = row;
        c.insets = new Insets(5, 0, 5, 8);
        c.anchor = GridBagConstraints.WEST;
        JLabel l = new JLabel(label);
        l.setForeground(Ui.MUTED);
        c.gridx = 0;
        card.add(l, c);
        field.setBackground(Ui.CARD_HI);
        field.setForeground(Ui.TEXT);
        field.setCaretColor(Ui.TEXT);
        field.setBorder(BorderFactory.createEmptyBorder(7, 10, 7, 10));
        c.gridx = 1;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        card.add(field, c);
        if (button != null) {
            c.gridx = 2;
            c.weightx = 0;
            c.fill = GridBagConstraints.NONE;
            card.add(button, c);
        }
    }

    /** Кнопка выбора папки (dir=true) или jar-файла. */
    private Ui.FlatButton pickButton(String text, boolean dir) {
        Ui.FlatButton b = new Ui.FlatButton(text, false);
        b.addActionListener(e -> {
            JFileChooser fc = new JFileChooser();
            if (dir) {
                fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            } else {
                fc.setFileFilter(new FileNameExtensionFilter("Мод Minecraft (*.jar)", "jar"));
            }
            if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                (dir ? mcDirField : modField).setText(fc.getSelectedFile().getAbsolutePath());
                saveSettings();
                refreshStatus();
            }
        });
        return b;
    }

    /** Перекрашивает все компоненты окна (после смены акцента). */
    private static void repaintAll(java.awt.Container c) {
        c.repaint();
        for (java.awt.Component child : c.getComponents()) {
            if (child instanceof java.awt.Container sub) repaintAll(sub);
        }
    }

    // ---------- Действия ----------

    private Path mcDir() {
        String t = mcDirField.getText().trim();
        return t.isEmpty() ? Installer.defaultMinecraftDir() : Paths.get(t);
    }

    private String version() {
        String v = versionField.getText().trim();
        return v.isEmpty() ? "1.21.11" : v;
    }

    private interface Step {
        void run() throws Exception;
    }

    private void runStep(int idx) {
        saveSettings();
        switch (idx) {
            case 0 -> async("Fabric", () -> installer.installFabric(mcDir(), version(), this));
            case 1 -> async("Fabric API", () -> installer.installFabricApi(mcDir(), version(), this));
            case 2 -> async("Мод", () -> installer.installMod(mcDir(), modPath(), this));
            default -> installer.openOfficialLauncher(this);
        }
    }

    private void runAll() {
        saveSettings();
        async("Установка", () -> {
            installer.installFabric(mcDir(), version(), this);
            installer.installFabricApi(mcDir(), version(), this);
            installer.installMod(mcDir(), modPath(), this);
            installer.openOfficialLauncher(this);
            log("Готово! В лаунчере Minecraft выбери профиль fabric-loader-" + version() + " и нажми «Играть».");
        });
    }

    private Path modPath() {
        String t = modField.getText().trim();
        if (!t.isEmpty()) return Paths.get(t);
        Path found = Installer.findModJar();
        if (found != null) {
            SwingUtilities.invokeLater(() -> modField.setText(found.toString()));
            log("Нашёл мод в «Загрузках»: " + found.getFileName());
        }
        return found;
    }

    /** Запускает шаг в отдельном потоке, чтобы окно не зависало. */
    private void async(String title, Step step) {
        if (busy) return;
        setBusy(true);
        new Thread(() -> {
            try {
                step.run();
                log("[" + title + "] успешно.");
            } catch (Exception e) {
                log("ОШИБКА [" + title + "]: " + e.getMessage());
            } finally {
                setBusy(false);
                SwingUtilities.invokeLater(this::refreshStatus);
            }
        }, "launcher-worker").start();
    }

    private void setBusy(boolean b) {
        busy = b;
        SwingUtilities.invokeLater(() -> {
            allButton.setEnabled(!b);
            for (Ui.FlatButton s : stepButtons) s.setEnabled(!b);
        });
    }

    /** Показывает, что уже установлено (проверяем файлы в папке Minecraft). */
    private void refreshStatus() {
        Path dir = mcDir();
        String v = version();
        set(0, Files.isDirectory(dir.resolve("versions")) && hasFabricVersion(dir, v));
        set(1, hasMod(dir, "fabric-api-*.jar"));
        set(2, hasMod(dir, "wastesvisuals-*.jar"));
        status[3].setText("Профиль: fabric-loader-" + v);
        status[3].setForeground(Ui.MUTED);
    }

    private void set(int i, boolean ok) {
        status[i].setText(ok ? "Установлено" : "Не установлено");
        status[i].setForeground(ok ? new Color(0x55C24A) : Ui.MUTED);
    }

    private static boolean hasFabricVersion(Path dir, String v) {
        try (var ds = Files.newDirectoryStream(dir.resolve("versions"), "fabric-loader-*-" + v)) {
            return ds.iterator().hasNext();
        } catch (IOException e) {
            return false;
        }
    }

    private static boolean hasMod(Path dir, String glob) {
        Path mods = dir.resolve("mods");
        if (!Files.isDirectory(mods)) return false;
        try (var ds = Files.newDirectoryStream(mods, glob)) {
            return ds.iterator().hasNext();
        } catch (IOException e) {
            return false;
        }
    }

    // ---------- Installer.Log ----------

    @Override
    public void log(String message) {
        SwingUtilities.invokeLater(() -> {
            logArea.append(message + "\n");
            logArea.setCaretPosition(logArea.getDocument().getLength());
        });
    }

    @Override
    public void progress(double value) {
        SwingUtilities.invokeLater(() -> {
            if (value < 0) {
                progress.setIndeterminate(true);
            } else {
                progress.setIndeterminate(false);
                progress.setValue((int) (value * 1000));
            }
        });
    }

    // ---------- Настройки ----------

    private void loadSettings() {
        if (Files.exists(SETTINGS)) {
            try (InputStream in = Files.newInputStream(SETTINGS)) {
                props.load(in);
            } catch (IOException ignored) { }
        }
        mcDirField.setText(props.getProperty("mcDir", Installer.defaultMinecraftDir().toString()));
        versionField.setText(props.getProperty("version", "1.21.11"));
        modField.setText(props.getProperty("mod", ""));
        String a = props.getProperty("accent");
        if (a != null) {
            try {
                Ui.accent = new Color(Integer.parseInt(a), true);
            } catch (NumberFormatException ignored) { }
        }
    }

    private void saveSettings() {
        props.setProperty("mcDir", mcDirField.getText().trim());
        props.setProperty("version", versionField.getText().trim());
        props.setProperty("mod", modField.getText().trim());
        props.setProperty("accent", Integer.toString(Ui.accent.getRGB()));
        try (OutputStream out = Files.newOutputStream(SETTINGS)) {
            props.store(out, "Wastes Launcher");
        } catch (IOException ignored) { }
    }
}
