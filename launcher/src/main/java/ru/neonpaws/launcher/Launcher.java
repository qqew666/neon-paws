package ru.neonpaws.launcher;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.concurrent.ExecutionException;
import java.util.prefs.Preferences;

public final class Launcher {
    private static final Color BG = new Color(0x100c19);
    private static final Color PANEL = new Color(0x1e152a);
    private static final Color BORDER = new Color(0x473156);
    private static final Color TEXT = new Color(0xffeff8);
    private static final Color MUTED = new Color(0xbcadc9);
    private static final Color PINK = new Color(0xff86b8);
    private static final Color MINT = new Color(0x8cf5d4);
    private static final URI PRISM_DOWNLOAD = URI.create("https://prismlauncher.org/download/");

    private final JFrame window = new JFrame("Neon Paws Launcher");
    private final Preferences preferences = Preferences.userNodeForPackage(Launcher.class);
    private final JLabel status = label("При первом запуске войди в аккаунт через Prism Launcher.", MUTED, 13, Font.PLAIN);
    private final JButton play = new ActionButton("Играть", true);
    private final JButton prism = new ActionButton("Открыть Prism", false);
    private final JButton settings = new ActionButton("Настройки", false);

    private Launcher() throws IOException {
        window.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        window.setIconImage(image("icon.png"));
        window.setMinimumSize(new Dimension(790, 480));
        window.setSize(928, 564);
        window.setLocationRelativeTo(null);

        JPanel root = new JPanel(new BorderLayout(0, 20));
        root.setBorder(new EmptyBorder(23, 28, 22, 28));
        root.setBackground(BG);
        root.add(header(), BorderLayout.NORTH);
        root.add(hero(), BorderLayout.CENTER);
        root.add(footer(), BorderLayout.SOUTH);
        window.setContentPane(root);
        window.getRootPane().setDefaultButton(play);
        play.addActionListener(event -> startPrism(true));
        prism.addActionListener(event -> startPrism(false));
        settings.addActionListener(event -> showSettings());
        window.setVisible(true);
    }

    public static void main(String[] args) {
        if (GraphicsEnvironment.isHeadless()) {
            System.err.println("Neon Paws нужен графический сеанс и Java 21 с поддержкой AWT.");
            System.exit(1);
        }
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
                new Launcher();
            } catch (Exception e) {
                JOptionPane.showMessageDialog(null, e.toString(), "Neon Paws Launcher", JOptionPane.ERROR_MESSAGE);
            }
        });
    }

    private JPanel header() throws IOException {
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        JPanel brand = new JPanel(new FlowLayout(FlowLayout.LEFT, 9, 0));
        brand.setOpaque(false);
        BufferedImage icon = image("icon.png");
        brand.add(new JLabel(new ImageIcon(icon.getScaledInstance(28, 28, Image.SCALE_AREA_AVERAGING))));
        brand.add(label("Neon Paws Launcher", TEXT, 15, Font.BOLD));
        header.add(brand, BorderLayout.WEST);
        header.add(settings, BorderLayout.EAST);
        return header;
    }

    private JPanel hero() throws IOException {
        JPanel hero = new Hero(image("intro.png"));
        hero.setLayout(new GridBagLayout());
        hero.setBorder(new EmptyBorder(24, 34, 24, 28));
        GridBagConstraints anchor = new GridBagConstraints();
        anchor.gridx = 0;
        anchor.gridy = 0;
        anchor.weightx = 0.46;
        anchor.weighty = 1;
        anchor.fill = GridBagConstraints.HORIZONTAL;
        anchor.anchor = GridBagConstraints.WEST;
        JPanel intro = new JPanel();
        intro.setLayout(new BoxLayout(intro, BoxLayout.Y_AXIS));
        intro.setOpaque(false);
        intro.add(label("Minecraft Java 1.21.1  /  Fabric", MINT, 13, Font.BOLD));
        intro.add(Box.createVerticalStrut(18));
        intro.add(label("Neon Paws", TEXT, 46, Font.BOLD));
        intro.add(Box.createVerticalStrut(13));
        intro.add(label("Неоновая ASCII-заставка", TEXT, 17, Font.PLAIN));
        intro.add(Box.createVerticalStrut(4));
        intro.add(label("и анимированные бойкиссеры.", MUTED, 16, Font.PLAIN));
        intro.add(Box.createVerticalStrut(26));
        intro.add(label("F8 переключает бойкиссера в игре.", PINK, 13, Font.PLAIN));
        hero.add(intro, anchor);
        anchor.gridx = 1;
        anchor.weightx = 0.54;
        hero.add(Box.createHorizontalGlue(), anchor);
        return hero;
    }

    private JPanel footer() {
        JPanel footer = new JPanel(new BorderLayout(14, 8));
        footer.setOpaque(false);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        buttons.add(prism);
        buttons.add(play);
        footer.add(status, BorderLayout.CENTER);
        footer.add(buttons, BorderLayout.EAST);
        return footer;
    }

    private void startPrism(boolean playGame) {
        setBusy(true);
        status.setForeground(MUTED);
        status.setText(playGame ? "Подготавливаю профиль Neon Paws…" : "Открываю Prism Launcher…");
        String program = preferences.get("prismProgram", "");
        String data = preferences.get("prismData", "");
        new SwingWorker<Prism, Void>() {
            @Override
            protected Prism doInBackground() throws IOException {
                Prism launcher = Prism.locate(program, data);
                launcher.start(playGame);
                return launcher;
            }

            @Override
            protected void done() {
                setBusy(false);
                try {
                    Prism launcher = get();
                    status.setForeground(MINT);
                    status.setText(playGame ? "Команда запуска передана Prism Launcher." : "Prism Launcher открыт.");
                    status.setToolTipText(launcher.dataPath().toString());
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause();
                    status.setForeground(PINK);
                    status.setText("Проверь настройки Prism Launcher.");
                    status.setToolTipText(null);
                    JOptionPane.showMessageDialog(window, cause.getMessage(), "Запуск Neon Paws", JOptionPane.WARNING_MESSAGE);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }.execute();
    }

    private void setBusy(boolean busy) {
        play.setEnabled(!busy);
        prism.setEnabled(!busy);
        settings.setEnabled(!busy);
    }

    private void showSettings() {
        JTextField program = new JTextField(preferences.get("prismProgram", ""), 30);
        JTextField data = new JTextField(preferences.get("prismData", ""), 30);
        JPanel fields = new JPanel(new GridLayout(0, 1, 0, 8));
        fields.add(new JLabel("Файл Prism Launcher"));
        fields.add(pathField(program, false));
        fields.add(new JLabel("Папка данных Prism Launcher"));
        fields.add(pathField(data, true));
        fields.add(new JLabel("Пустые поля включают автоматический поиск."));
        JButton download = new JButton("Скачать Prism Launcher");
        download.addActionListener(event -> {
            try {
                Desktop.getDesktop().browse(PRISM_DOWNLOAD);
            } catch (IOException | UnsupportedOperationException e) {
                JOptionPane.showMessageDialog(window, PRISM_DOWNLOAD.toString(), "Скачать Prism Launcher",
                        JOptionPane.INFORMATION_MESSAGE);
            }
        });
        fields.add(download);
        int result = JOptionPane.showOptionDialog(window, fields, "Настройки Prism", JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE, null, new String[]{"Сохранить", "Отмена"}, "Сохранить");
        if (result == JOptionPane.OK_OPTION) {
            preferences.put("prismProgram", program.getText().strip());
            preferences.put("prismData", data.getText().strip());
        }
    }

    private JPanel pathField(JTextField field, boolean directory) {
        JPanel row = new JPanel(new BorderLayout(7, 0));
        JButton browse = new JButton("Выбрать…");
        browse.addActionListener(event -> {
            JFileChooser picker = new JFileChooser();
            picker.setFileSelectionMode(directory ? JFileChooser.DIRECTORIES_ONLY : JFileChooser.FILES_AND_DIRECTORIES);
            if (picker.showOpenDialog(window) == JFileChooser.APPROVE_OPTION) {
                field.setText(picker.getSelectedFile().getAbsolutePath());
            }
        });
        row.add(field, BorderLayout.CENTER);
        row.add(browse, BorderLayout.EAST);
        return row;
    }

    private static BufferedImage image(String filename) throws IOException {
        try (InputStream input = Launcher.class.getResourceAsStream("/" + filename)) {
            if (input == null) {
                throw new IOException("В сборке отсутствует " + filename);
            }
            BufferedImage image = ImageIO.read(input);
            if (image == null) {
                throw new IOException("Изображение повреждено: " + filename);
            }
            return image;
        }
    }

    private static JLabel label(String content, Color color, int size, int weight) {
        JLabel label = new JLabel(content);
        label.setForeground(color);
        label.setFont(new Font(Font.SANS_SERIF, weight, size));
        return label;
    }

    private static final class Hero extends JPanel {
        private final BufferedImage atlas;
        private final long began = System.nanoTime();
        private int frame;

        private Hero(BufferedImage atlas) {
            this.atlas = atlas;
            setOpaque(false);
            Timer timer = new Timer(32, event -> {
                frame = Math.min(31, (int) ((System.nanoTime() - began) / 80_000_000L));
                if (frame == 31) {
                    ((Timer) event.getSource()).stop();
                }
                repaint();
            });
            timer.start();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int width = getWidth();
                int height = getHeight();
                g.setPaint(new GradientPaint(0, 0, new Color(0x221731), width, height, new Color(0x160e25)));
                g.fillRoundRect(0, 0, width - 1, height - 1, 28, 28);
                g.setColor(BORDER);
                g.drawRoundRect(0, 0, width - 1, height - 1, 28, 28);
                int artWidth = width / 2 - 17;
                int artHeight = artWidth * 168 / 384;
                int left = width - artWidth - 14;
                int top = (height - artHeight) / 2;
                Point center = new Point(left + artWidth / 2, height / 2);
                g.setPaint(new RadialGradientPaint(center, Math.max(1, artWidth / 2),
                        new float[]{0f, .52f, 1f}, new Color[]{new Color(0x78613892, true),
                        new Color(0x46673f95, true), new Color(0x00733898, true)}));
                g.fillRect(left, 1, artWidth, height - 2);
                g.setColor(new Color(0x4a77628a, true));
                for (int y = top - 26; y < top + artHeight + 26; y += 14) {
                    for (int x = left + 10; x < left + artWidth - 8; x += 14) {
                        g.fillRect(x, y, 1, 1);
                    }
                }
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
                int u = frame % 4 * 384;
                int v = frame / 4 * 168;
                g.drawImage(atlas, left, top, left + artWidth, top + artHeight, u, v, u + 384, v + 168, null);
                g.setColor(PINK);
                g.drawLine(left + 8, top - 15, left + 22, top - 15);
                g.drawLine(left + 8, top - 15, left + 8, top - 5);
                g.setColor(MINT);
                int right = left + artWidth - 10;
                int bottom = top + artHeight + 15;
                g.drawLine(right, bottom, right - 14, bottom);
                g.drawLine(right, bottom, right, bottom - 10);
            } finally {
                g.dispose();
            }
        }
    }

    private static final class ActionButton extends JButton {
        private final boolean primary;

        private ActionButton(String name, boolean primary) {
            super(name);
            this.primary = primary;
            setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
            setForeground(primary ? new Color(0x281024) : TEXT);
            setBorder(new EmptyBorder(10, primary ? 40 : 16, 10, primary ? 40 : 16));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setRolloverEnabled(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Color fill = primary ? PINK : PANEL;
                if (!isEnabled()) {
                    fill = fill.darker();
                } else if (getModel().isPressed()) {
                    fill = fill.darker();
                } else if (getModel().isRollover()) {
                    fill = fill.brighter();
                }
                g.setColor(fill);
                g.fillRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 12, 12);
                g.setColor(hasFocus() ? MINT : primary ? PINK : BORDER);
                g.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 12, 12);
            } finally {
                g.dispose();
            }
            super.paintComponent(graphics);
        }
    }
}
