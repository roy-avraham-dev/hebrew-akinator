package akinator;

import java.util.ArrayList;
import java.util.List;

/**
 * ניהול משחק אחד: בוחר את השאלה הבאה, מחליט מתי לנחש, ומעדכן את הרשת אחרי כל תשובה.
 *
 * בחירת השאלה: לכל שאלה שעוד לא נשאלה מחשבים כמה "אי־ודאות" (אנטרופיה) תישאר בממוצע
 * אחרי שהשחקן יענה עליה, ובוחרים את השאלה שמשאירה הכי מעט. זו השאלה שנותנת הכי הרבה מידע.
 */
public class GameEngine {

    public static final int MAX_QUESTIONS = 30;   // מעל 30 שאלות (כולל ניחושים) - המשחק נכשל
    private static final int MAX_CANDIDATES = 800; // כמה מועמדים מובילים לוקחים בחשבון בבחירת שאלה
    private static final int MAX_BIRTH_QUESTIONS = 3;
    // מדיניות הניחוש - הערכים נבחרו בהשוואה של כמה אפשרויות בסימולציה (Simulator)
    private static final double GUESS_SURE = 0.40, GUESS_LEAD = 0.20, GUESS_RATIO = 1.8;
    private static final int GUESS_MIN_Q = 5;

    public enum Kind { QUESTION, GUESS, LOST }

    /** הצעד הבא של המחשב: שאלה, ניחוש, או הודעה שהמשחק נכשל */
    public record Step(Kind kind, int index, String text) { }

    /** מועמד והסתברות - בשביל הפאנל "על מי המחשב חושב" */
    public record Candidate(String name, double probability) { }

    // אילו שאלות כבר "ידועות" אחרי תשובה מסוימת. החישוב לוקח זמן, ולכן נעשה פעם אחת ונשמר לכל המשחקים
    private static boolean[][][] implied;

    private final KnowledgeBase kb;
    private final NeuralModel model;
    private final double[] z;               // הציון הנוכחי של כל אדם
    private final boolean[] asked, excluded;
    private final List<NeuralModel.Answer> answers = new ArrayList<>();
    private int count = 0, birthQuestions = 0;
    private Step current;
    private boolean over = false;

    public GameEngine(KnowledgeBase kb, NeuralModel model) {
        this.kb = kb;
        this.model = model;
        z = model.bias.clone();
        asked = new boolean[kb.numQuestions()];
        excluded = new boolean[kb.numPeople()];
        if (implied == null) implied = kb.computeImplications();
    }

    public int questionsUsed() { return count; }

    public boolean isOver() { return over; }

    public List<NeuralModel.Answer> answers() { return answers; }

    /** מחליט מה לעשות עכשיו: לשאול או לנחש */
    public Step next() {
        if (count >= MAX_QUESTIONS) {
            over = true;
            return current = new Step(Kind.LOST, -1, "נכשלתי - לא הצלחתי לנחש תוך " + MAX_QUESTIONS + " שאלות");
        }
        int[] cand = candidates(MAX_CANDIDATES);
        double[] p = probabilities(cand);
        double p1 = p[0], p2 = p.length > 1 ? p[1] : 0;
        int left = MAX_QUESTIONS - count;

        boolean guess = p1 >= GUESS_SURE                                         // בטוח מספיק
                || (count >= GUESS_MIN_Q && p1 >= GUESS_LEAD && p1 >= GUESS_RATIO * p2) // מוביל בפער גדול על המקום השני
                || left <= 3;                                                            // נשארו מעט שאלות - עדיף לנחש

        if (!guess) {
            int q = bestQuestion(cand, p);
            if (q >= 0) return current = new Step(Kind.QUESTION, q, kb.questions[q]);
        }
        return current = new Step(Kind.GUESS, cand[0], "האם זה " + kb.names[cand[0]] + "?");
    }

    /** תשובה לשאלה: yes=true/false, או null עבור "לא יודע" */
    public void answer(Boolean yes) {
        if (current == null || current.kind() != Kind.QUESTION) throw new IllegalStateException("אין שאלה פתוחה");
        int q = current.index();
        asked[q] = true;
        if (kb.kinds[q].equals("born_before")) birthQuestions++;
        count++;
        if (yes == null) return;              // "לא יודע" לא משנה כלום, אבל נספר כשאלה
        answers.add(new NeuralModel.Answer(q, yes));
        boolean[] skip = implied[q][yes ? 1 : 0];   // שאלות שהתשובה עליהן כבר ברורה - לא נשאל אותן
        for (int q2 = 0; q2 < skip.length; q2++) if (skip[q2]) asked[q2] = true;
        for (int i = 0; i < z.length; i++) z[i] += model.weight(i, q, yes);
    }

    /** תשובה לניחוש. מחזיר true אם המחשב ניצח */
    public boolean guessResult(boolean correct) {
        if (current == null || current.kind() != Kind.GUESS) throw new IllegalStateException("אין ניחוש פתוח");
        count++;
        if (correct) {
            over = true;
            model.train(current.index(), answers);   // לומדים מהמשחק
            return true;
        }
        excluded[current.index()] = true;
        return false;
    }

    /** אחרי הפסד: השחקן אומר על מי חשב, והרשת לומדת מזה */
    public void learnAfterLoss(int person) {
        model.train(person, answers);
    }

    /** המועמדים המובילים והסתברויותיהם - כדי להראות "מה המחשב חושב" */
    public List<Candidate> topCandidates(int k) {
        int[] cand = candidates(MAX_CANDIDATES);
        double[] p = probabilities(cand);
        List<Candidate> out = new ArrayList<>();
        for (int j = 0; j < Math.min(k, cand.length); j++) out.add(new Candidate(kb.names[cand[j]], p[j]));
        return out;
    }

    // ---------------- חישובים פנימיים ----------------

    /** האנשים עם הציון הגבוה ביותר, ממוינים מהגבוה לנמוך */
    private int[] candidates(int max) {
        double best = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < z.length; i++) if (!excluded[i]) best = Math.max(best, z[i]);
        List<Integer> list = new ArrayList<>();
        for (int i = 0; i < z.length; i++) {
            if (!excluded[i] && z[i] > best - 12) list.add(i);   // מי שרחוק מדי מהמוביל - כמעט אפס סיכוי
        }
        list.sort((a, b) -> Double.compare(z[b], z[a]));
        if (list.size() > max) list = list.subList(0, max);
        return list.stream().mapToInt(Integer::intValue).toArray();
    }

    private double[] probabilities(int[] cand) {
        double[] sub = new double[cand.length];
        for (int j = 0; j < cand.length; j++) sub[j] = z[cand[j]];
        return NeuralModel.softmax(sub);
    }

    /** השאלה שמשאירה בממוצע הכי מעט אי־ודאות אחרי התשובה */
    private int bestQuestion(int[] cand, double[] p) {
        int best = -1;
        double bestEntropy = Double.MAX_VALUE;
        double[] py = new double[cand.length];
        for (int q = 0; q < kb.numQuestions(); q++) {
            if (asked[q] || kb.kinds[q].startsWith("off_")) continue;   // שאלות שהוסרו לא נשאלות
            if (kb.kinds[q].equals("born_before") && birthQuestions >= MAX_BIRTH_QUESTIONS) continue;
            double yes = 0;
            for (int j = 0; j < cand.length; j++) {
                py[j] = model.probYes(cand[j], q);
                yes += p[j] * py[j];
            }
            double no = 1 - yes;
            if (yes < 1e-6 || no < 1e-6) continue;   // שאלה שכולם יענו עליה אותו דבר - חסרת תועלת
            double hYes = 0, hNo = 0;
            for (int j = 0; j < cand.length; j++) {
                double a = p[j] * py[j] / yes, b = p[j] * (1 - py[j]) / no;
                if (a > 1e-12) hYes -= a * Math.log(a);
                if (b > 1e-12) hNo -= b * Math.log(b);
            }
            double expected = yes * hYes + no * hNo;
            if (expected < bestEntropy) { bestEntropy = expected; best = q; }
        }
        return best;
    }
}
