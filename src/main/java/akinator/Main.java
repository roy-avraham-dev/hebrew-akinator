package akinator;

import javax.swing.SwingUtilities;
import java.io.File;

/**
 * נקודת הכניסה.
 * הרצה רגילה - פותחת את חלון המשחק.
 * הרצה עם הארגומנט sim - מריצה בדיקה אוטומטית של 500 משחקים ומדפיסה את אחוזי ההצלחה.
 */
public class Main {

    /** הקובץ שבו נשמר מה שהרשת למדה מהמשחקים (נוצר בתיקיית הפרויקט) */
    public static final File LEARNED_FILE = new File("learned_model.bin");

    public static void main(String[] args) throws Exception {
        KnowledgeBase kb = new KnowledgeBase();
        NeuralModel model = new NeuralModel(kb);
        if (LEARNED_FILE.exists()) {
            try {
                model.load(LEARNED_FILE);
            } catch (Exception e) {
                System.out.println("קובץ הלמידה הישן לא מתאים למאגר הנוכחי - מתחילים ללמוד מחדש");
                model.reset();
            }
        }

        if (args.length > 0 && args[0].equals("sim")) {
            System.out.println("מאגר: " + kb.numPeople() + " אנשים, " + kb.numQuestions() + " שאלות");
            System.out.println("שחקן שעונה כמו אדם אמיתי: 5% לא יודע, טעויות שתלויות בסוג השאלה, ו־3% מקומות שבהם המאגר שגוי");
            Simulator.run(kb, model, 500, 0.05, 0.01, 0.03, false);
            return;
        }
        SwingUtilities.invokeLater(() -> new GameWindow(kb, model).setVisible(true));
    }
}
