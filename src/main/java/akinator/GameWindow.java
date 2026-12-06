package akinator;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.io.IOException;
import java.util.List;

/**
 * חלון המשחק - עיצוב כהה ומודרני בעברית.
 * השחקן עונה רק בשלוש דרכים: כן / לא / לא יודע (ועל ניחוש: כן / לא).
 */
public class GameWindow extends JFrame {

    // ---------- צבעים וגופנים ----------
    static final Color BG_TOP = new Color(0x0F172A), BG_BOTTOM = new Color(0x1E1B4B);
    static final Color CARD = new Color(255, 255, 255, 14), CARD_BORDER = new Color(255, 255, 255, 28);
    static final Color TEXT = new Color(0xF1F5F9), MUTED = new Color(0x94A3B8);
    static final Color INDIGO = new Color(0x6366F1), PINK = new Color(0xEC4899);
    static final Color GREEN = new Color(0x22C55E), RED = new Color(0xEF4444), SLATE = new Color(0x475569);
    static final String FONT = "Segoe UI";

    private final KnowledgeBase kb;
    private final NeuralModel model;
    private GameEngine game;
    private GameEngine.Step step;

    private final JLabel counter = label("", 14, Font.PLAIN, MUTED);
    private final ProgressBar progress = new ProgressBar();
    private final JLabel badge = label("", 13, Font.BOLD, INDIGO);
    private final JLabel questionLabel = label("", 28, Font.BOLD, TEXT);
    private final JLabel subLabel = label("", 15, Font.PLAIN, MUTED);
    private final PillButton yes = new PillButton("כן", GREEN), no = new PillButton("לא", RED),
            dontKnow = new PillButton("לא יודע", SLATE), start = new PillButton("בוא נתחיל", INDIGO);
    private final JPanel answerRow = row(), endRow = row();
    private final ThinkingPanel thinking = new ThinkingPanel();
    private final JCheckBox showThinking = new JCheckBox("הצג על מי המחשב חושב");
    private final JComboBox<String> whoBox = new JComboBox<>();

    public GameWindow(KnowledgeBase kb, NeuralModel model) {
        super("המחשב מנחש");
        this.kb = kb;
        this.model = model;
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(980, 620);
        setMinimumSize(new Dimension(820, 560));
        setLocationRelativeTo(null);
        buildLayout();
        showWelcome();
    }

    // ---------------- בניית המסך ----------------

    private void buildLayout() {
        JPanel root = new GradientPanel(new BorderLayout(20, 20));
        root.setBorder(new EmptyBorder(26, 32, 22, 32));

        // כותרת + התקדמות
        JLabel title = label("המחשב מנחש", 24, Font.BOLD, TEXT);
        JLabel tagline = label("חשוב על מישהו מפורסם, ואני אגלה מי זה", 14, Font.PLAIN, MUTED);
        JPanel titles = column();
        titles.add(title);
        titles.add(Box.createVerticalStrut(2));
        titles.add(tagline);
        JPanel progressBox = column();
        counter.setAlignmentX(Component.LEFT_ALIGNMENT);
        progress.setAlignmentX(Component.LEFT_ALIGNMENT);
        progressBox.add(counter);
        progressBox.add(Box.createVerticalStrut(8));
        progressBox.add(progress);
        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        top.add(titles, BorderLayout.LINE_START);
        top.add(progressBox, BorderLayout.LINE_END);
        root.add(top, BorderLayout.NORTH);

        // הכרטיס המרכזי
        RoundedPanel card = new RoundedPanel(new GridBagLayout(), 28);
        card.setBorder(new EmptyBorder(30, 36, 30, 36));
        JPanel content = column();
        for (JComponent c : new JComponent[]{badge, questionLabel, subLabel}) {
            c.setAlignmentX(Component.CENTER_ALIGNMENT);
            ((JLabel) c).setHorizontalAlignment(SwingConstants.CENTER);
        }
        content.add(badge);
        content.add(Box.createVerticalStrut(14));
        content.add(questionLabel);
        content.add(Box.createVerticalStrut(10));
        content.add(subLabel);
        content.add(Box.createVerticalStrut(38));
        answerRow.setAlignmentX(Component.CENTER_ALIGNMENT);
        endRow.setAlignmentX(Component.CENTER_ALIGNMENT);
        content.add(answerRow);
        content.add(endRow);
        card.add(content);
        root.add(card, BorderLayout.CENTER);

        yes.addActionListener(e -> onAnswer(true));
        no.addActionListener(e -> onAnswer(false));
        dontKnow.addActionListener(e -> onAnswer(null));
        answerRow.add(yes);
        answerRow.add(no);
        answerRow.add(dontKnow);
        start.addActionListener(e -> newGame());
        endRow.add(start);

        // פאנל "על מי המחשב חושב"
        thinking.setPreferredSize(new Dimension(250, 0));
        thinking.setVisible(false);
        root.add(thinking, BorderLayout.LINE_END);

        // שורה תחתונה
        showThinking.setOpaque(false);
        showThinking.setFocusPainted(false);
        showThinking.setFont(new Font(FONT, Font.PLAIN, 13));
        showThinking.setForeground(MUTED);
        showThinking.addActionListener(e -> {
            thinking.setVisible(showThinking.isSelected());
            refreshThinking();
            revalidate();
        });
        JLabel reset = label("אפס את מה שהמחשב למד", 12, Font.PLAIN, new Color(0x64748B));
        reset.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        reset.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) { resetLearning(); }
            @Override public void mouseEntered(MouseEvent e) { reset.setForeground(MUTED); }
            @Override public void mouseExited(MouseEvent e) { reset.setForeground(new Color(0x64748B)); }
        });
        JPanel bottom = new JPanel(new BorderLayout());
        bottom.setOpaque(false);
        bottom.add(showThinking, BorderLayout.LINE_START);
        bottom.add(reset, BorderLayout.LINE_END);
        root.add(bottom, BorderLayout.SOUTH);

        // תיבת חיפוש שם (מופיעה רק אחרי הפסד)
        whoBox.setEditable(true);
        whoBox.setFont(new Font(FONT, Font.PLAIN, 15));
        whoBox.setPreferredSize(new Dimension(240, 40));
        JTextField editor = (JTextField) whoBox.getEditor().getEditorComponent();
        editor.addKeyListener(new KeyAdapter() {
            @Override public void keyReleased(KeyEvent e) {
                int k = e.getKeyCode();
                if (k == KeyEvent.VK_UP || k == KeyEvent.VK_DOWN || k == KeyEvent.VK_ENTER) return;
                filterNames(editor.getText());
            }
        });

        setContentPane(root);
        applyComponentOrientation(ComponentOrientation.RIGHT_TO_LEFT);
    }

    // ---------------- מהלך המשחק ----------------

    private void showWelcome() {
        setTexts("✦  מוכן?  ✦", "חשוב על אדם מפורסם", "אמיתי או מהתנ\"ך - אנסה לנחש מי זה תוך 30 שאלות", TEXT);
        counter.setText("שאלה 0 מתוך " + GameEngine.MAX_QUESTIONS);
        progress.setValue(0);
        showButtons(false);
    }

    private void newGame() {
        game = new GameEngine(kb, model);
        endRow.removeAll();
        endRow.add(start);
        showButtons(true);
        advance();
    }

    /** מבקש מהמנוע את הצעד הבא ומציג אותו */
    private void advance() {
        step = game.next();
        int shown = Math.min(game.questionsUsed() + 1, GameEngine.MAX_QUESTIONS);
        counter.setText("שאלה " + shown + " מתוך " + GameEngine.MAX_QUESTIONS);
        progress.setValue((double) game.questionsUsed() / GameEngine.MAX_QUESTIONS);
        switch (step.kind()) {
            case QUESTION -> {
                setTexts("שאלה " + shown, step.text(), " ", TEXT);
                dontKnow.setVisible(true);
            }
            case GUESS -> {
                setTexts("ניחוש", step.text(), "צדקתי?", TEXT);
                dontKnow.setVisible(false);
            }
            case LOST -> lost();
        }
        refreshThinking();
    }

    private void onAnswer(Boolean answer) {
        if (step.kind() == GameEngine.Kind.GUESS) {
            if (answer == null) return;
            if (game.guessResult(answer)) { won(); return; }
        } else {
            game.answer(answer);
        }
        advance();
    }

    private void won() {
        saveModel();
        progress.setValue((double) game.questionsUsed() / GameEngine.MAX_QUESTIONS);
        counter.setText("ניצחתי אחרי " + game.questionsUsed() + " שאלות");
        setTexts("ניצחון", "ניחשתי!", "למדתי מהמשחק הזה - בפעם הבאה אהיה חכם יותר", GREEN);
        start.setText("משחק חדש");
        showButtons(false);
        refreshThinking();
    }

    private void lost() {
        setTexts("הפסד", "ניצחת אותי", "על מי חשבת? כך אלמד לפעם הבאה", RED);
        showButtons(false);
        endRow.removeAll();
        PillButton teach = new PillButton("למד", INDIGO);
        teach.addActionListener(e -> teach());
        whoBox.removeAllItems();
        ((JTextField) whoBox.getEditor().getEditorComponent()).setText("");
        start.setText("משחק חדש");
        endRow.add(whoBox);
        endRow.add(teach);
        endRow.add(start);
        endRow.applyComponentOrientation(ComponentOrientation.RIGHT_TO_LEFT);
        endRow.revalidate();
        endRow.repaint();
    }

    private void teach() {
        Object chosen = whoBox.getEditor().getItem();
        int person = chosen == null ? -1 : kb.findPerson(chosen.toString());
        if (person < 0) {
            JOptionPane.showMessageDialog(this, "לא מצאתי את השם במאגר. נסה לבחור מהרשימה שנפתחת כשמקלידים.", "", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        game.learnAfterLoss(person);
        saveModel();
        setTexts("למדתי", "תודה!", "למדתי משהו חדש על " + kb.names[person], TEXT);
        endRow.removeAll();
        endRow.add(start);
        endRow.revalidate();
        endRow.repaint();
    }

    private void filterNames(String text) {
        String t = text.trim();
        DefaultComboBoxModel<String> m = new DefaultComboBoxModel<>();
        if (t.length() >= 2) {
            for (String n : kb.names) {
                if (n.contains(t)) m.addElement(n);
                if (m.getSize() >= 15) break;
            }
        }
        whoBox.setModel(m);
        ((JTextField) whoBox.getEditor().getEditorComponent()).setText(text);
        if (m.getSize() > 0) whoBox.showPopup(); else whoBox.hidePopup();
    }

    private void resetLearning() {
        int ok = JOptionPane.showConfirmDialog(this, "למחוק את כל מה שהמחשב למד מהמשחקים?", "איפוס", JOptionPane.YES_NO_OPTION);
        if (ok != JOptionPane.YES_OPTION) return;
        model.reset();
        if (Main.LEARNED_FILE.exists() && !Main.LEARNED_FILE.delete()) saveModel();
    }

    private void saveModel() {
        try {
            model.save(Main.LEARNED_FILE);
        } catch (IOException ex) {
            System.err.println("שמירת הלמידה נכשלה: " + ex.getMessage());
        }
    }

    // ---------------- עזרים ----------------

    private void refreshThinking() {
        if (!thinking.isVisible() || game == null) return;
        thinking.setData(game.topCandidates(6));
    }

    private void showButtons(boolean playing) {
        answerRow.setVisible(playing);
        endRow.setVisible(!playing);
        dontKnow.setVisible(true);
    }

    private void setTexts(String badgeText, String main, String sub, Color mainColor) {
        badge.setText(badgeText.toUpperCase());
        questionLabel.setForeground(mainColor);
        questionLabel.setText("<html><div dir='rtl' style='text-align:center;width:430px'>" + main + "</div></html>");
        subLabel.setText(sub);
    }

    static JLabel label(String text, int size, int style, Color color) {
        JLabel l = new JLabel(text);
        l.setFont(new Font(FONT, style, size));
        l.setForeground(color);
        return l;
    }

    private static JPanel row() {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.CENTER, 14, 0));
        p.setOpaque(false);
        return p;
    }

    private static JPanel column() {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        return p;
    }

    private static Graphics2D smooth(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        return g;
    }

    // ---------------- רכיבים מצוירים ----------------

    /** רקע בגרדיאנט כהה */
    private static class GradientPanel extends JPanel {
        GradientPanel(LayoutManager lm) { super(lm); }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = smooth(g0);
            g.setPaint(new GradientPaint(0, 0, BG_TOP, getWidth(), getHeight(), BG_BOTTOM));
            g.fillRect(0, 0, getWidth(), getHeight());
            g.setPaint(new RadialGradientPaint(getWidth() * 0.8f, getHeight() * 0.1f, getWidth() * 0.5f,
                    new float[]{0f, 1f}, new Color[]{new Color(99, 102, 241, 45), new Color(99, 102, 241, 0)}));
            g.fillRect(0, 0, getWidth(), getHeight());
            g.dispose();
        }
    }

    /** כרטיס חצי־שקוף עם פינות מעוגלות */
    private static class RoundedPanel extends JPanel {
        private final int radius;

        RoundedPanel(LayoutManager lm, int radius) {
            super(lm);
            this.radius = radius;
            setOpaque(false);
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = smooth(g0);
            RoundRectangle2D r = new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1f, getHeight() - 1f, radius, radius);
            g.setColor(CARD);
            g.fill(r);
            g.setColor(CARD_BORDER);
            g.draw(r);
            g.dispose();
        }
    }

    /** כפתור עגול בצבע מלא, שמתבהר כשהעכבר מעליו */
    private static class PillButton extends JButton {
        private final Color color;
        private boolean hover;

        PillButton(String text, Color color) {
            super(text);
            this.color = color;
            setFont(new Font(FONT, Font.BOLD, 17));
            setForeground(Color.WHITE);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setBorder(new EmptyBorder(12, 34, 12, 34));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
            });
        }

        @Override public Dimension getPreferredSize() {
            Dimension d = super.getPreferredSize();
            return new Dimension(Math.max(d.width, 130), 50);
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = smooth(g0);
            int h = getHeight();
            Color c = hover ? color.brighter() : color;
            g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 60));
            g.fillRoundRect(2, 5, getWidth() - 4, h - 5, h, h);   // צל עדין
            g.setPaint(new GradientPaint(0, 0, c.brighter(), 0, h, c));
            g.fillRoundRect(0, 0, getWidth(), h - 4, h, h);
            g.dispose();
            super.paintComponent(g0);
        }
    }

    /** פס התקדמות דק בגרדיאנט: כמה מתוך 30 השאלות כבר נוצלו */
    private static class ProgressBar extends JComponent {
        private double value;

        ProgressBar() {
            setPreferredSize(new Dimension(220, 8));
            setMaximumSize(new Dimension(220, 8));
        }

        void setValue(double v) { value = Math.max(0, Math.min(1, v)); repaint(); }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = smooth(g0);
            int w = getWidth(), h = getHeight();
            g.setColor(new Color(255, 255, 255, 25));
            g.fillRoundRect(0, 0, w, h, h, h);
            int fill = (int) Math.round(w * value);
            if (fill > 0) {
                g.setPaint(new GradientPaint(w, 0, INDIGO, w - fill, 0, PINK));
                g.fillRoundRect(w - fill, 0, fill, h, h, h);   // מתמלא מימין לשמאל
            }
            g.dispose();
        }
    }

    /** פאנל צד שמציג את המועמדים המובילים ואת ההסתברות של כל אחד */
    private static class ThinkingPanel extends JComponent {
        private List<GameEngine.Candidate> data = List.of();

        void setData(List<GameEngine.Candidate> d) { data = d; repaint(); }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = smooth(g0);
            int w = getWidth(), pad = 20;
            RoundRectangle2D r = new RoundRectangle2D.Float(0.5f, 0.5f, w - 1f, getHeight() - 1f, 28, 28);
            g.setColor(CARD);
            g.fill(r);
            g.setColor(CARD_BORDER);
            g.draw(r);

            int y = 40;
            g.setFont(new Font(FONT, Font.BOLD, 15));
            g.setColor(TEXT);
            drawRight(g, "על מי אני חושב", w - pad, y);
            y += 20;
            g.setFont(new Font(FONT, Font.PLAIN, 12));
            g.setColor(MUTED);
            drawRight(g, "הסתברות לפי הרשת", w - pad, y);
            y += 30;

            for (int k = 0; k < data.size(); k++) {
                GameEngine.Candidate c = data.get(k);
                double p = c.probability();
                g.setFont(new Font(FONT, k == 0 ? Font.BOLD : Font.PLAIN, 14));
                g.setColor(k == 0 ? TEXT : new Color(0xCBD5E1));
                drawRight(g, c.name(), w - pad, y);
                g.setFont(new Font(FONT, Font.BOLD, 13));
                g.setColor(k == 0 ? PINK : MUTED);
                g.drawString(Math.round(p * 100) + "%", pad, y);
                y += 10;
                int barW = w - 2 * pad;
                g.setColor(new Color(255, 255, 255, 20));
                g.fillRoundRect(pad, y, barW, 6, 6, 6);
                int fill = Math.max(4, (int) Math.round(barW * p));
                g.setPaint(new GradientPaint(w - pad, 0, INDIGO, w - pad - fill, 0, PINK));
                g.fillRoundRect(w - pad - fill, y, fill, 6, 6, 6);
                y += 34;
            }
            g.dispose();
        }

        private static void drawRight(Graphics2D g, String s, int right, int y) {
            g.drawString(s, right - g.getFontMetrics().stringWidth(s), y);
        }
    }
}
