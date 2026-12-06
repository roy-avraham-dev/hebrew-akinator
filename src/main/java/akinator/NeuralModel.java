package akinator;

import java.io.*;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * הרשת: לכל זוג (אדם, שאלה) יש נוירון אחד עם משקל θ ופונקציית סיגמואיד,
 * שמחזיר את ההסתברות שהתשובה ה"אמיתית" על האדם הזה היא "כן":
 *
 *     p = sigmoid(θ[i][q])
 *
 * אבל אנשים טועים. לכל שאלה יש גם "שיעור טעות" ε[q] - כמה פעמים שחקנים עונים עליה הפוך מהאמת
 * (על "האם הוא נולד בחיפה?" טועים הרבה יותר מאשר על "האם זה גבר?"). לכן ההסתברות שהשחקן יענה "כן" היא:
 *
 *     P(כן | i, q) = (1 − ε[q]) · p + ε[q] · (1 − p)
 *
 * כדי לנחש, משלבים את כל התשובות עם ההסתברות המוקדמת של כל אדם (bias) לשכבת softmax:
 *
 *     z_i = bias_i + Σ log P(התשובה שניתנה | i, q)      ←  ציון לכל אדם
 *     P(השחקן חושב על i) = softmax(z)_i                  ←  התפלגות על כל המאגר
 *
 * שלושה דברים נלמדים מכל משחק:
 *   1. θ - איך אנשים עונים על כל אדם (מתקן טעויות במאגר), בירידה בגרדיאנט.
 *   2. ε - כמה אפשר לסמוך על כל שאלה. שאלה אמינה נותנת יותר מידע, ולכן המנוע יעדיף אותה.
 *   3. bias - על מי אנשים באמת חושבים. מי שנבחר הרבה מקבל עדיפות בהמשך.
 */
public class NeuralModel {

    private static final double P_MATCH = 0.97;       // ההסתברות ההתחלתית שהמאגר צודק
    private static final double LEARNING_RATE = 0.5;
    private static final float MAX_THETA = 4.6f;      // מגביל את ההסתברויות לטווח 1%-99%
    private static final int EPS_PRIOR_WEIGHT = 20;   // כמה "משחקים מדומים" שווה ההערכה ההתחלתית של ε

    /** הערכה התחלתית של שיעור הטעות לכל סוג שאלה (עד שהרשת תלמד את הערך האמיתי) */
    private static final Map<String, Double> EPS0 = Map.ofEntries(
            Map.entry("male", 0.01), Map.entry("alive", 0.03), Map.entry("bib", 0.02), Map.entry("world", 0.10),
            Map.entry("born_before", 0.06), Map.entry("born_after", 0.05), Map.entry("cat", 0.05), Map.entry("occ", 0.08),
            Map.entry("cit", 0.05), Map.entry("region", 0.05), Map.entry("grp", 0.06), Map.entry("comp", 0.05),
            Map.entry("story", 0.04), Map.entry("istory", 0.06), Map.entry("bibbook", 0.10), Map.entry("bibstory", 0.08),
            Map.entry("genre", 0.10), Map.entry("instr", 0.10), Map.entry("birth", 0.10), Map.entry("pos", 0.08),
            Map.entry("party", 0.08), Map.entry("spouse", 0.10), Map.entry("online", 0.05));

    private final KnowledgeBase kb;
    private final int N, Q;
    final double[] bias;           // ההסתברות המוקדמת של כל אדם (בלוגריתם), כולל מה שנלמד
    private final float[] theta;   // theta[i*Q+q] - המשקל של הנוירון
    private final float[] pTrue;   // sigmoid(θ) - נשמר מראש כדי שהחישוב יהיה מהיר
    private final boolean[] changed;
    private final double[] eps0;   // שיעור הטעות ההתחלתי לכל שאלה
    private final int[] agree, disagree;  // סטטיסטיקה מהמשחקים: כמה פעמים התשובה התאימה לרשת
    private final double[] eps;    // שיעור הטעות הנוכחי לכל שאלה
    private final int[] chosen;    // כמה פעמים כל אדם היה התשובה הנכונה

    public NeuralModel(KnowledgeBase kb) {
        this.kb = kb;
        N = kb.numPeople();
        Q = kb.numQuestions();
        bias = new double[N];
        theta = new float[N * Q];
        pTrue = new float[N * Q];
        changed = new boolean[N * Q];
        eps0 = new double[Q];
        eps = new double[Q];
        agree = new int[Q];
        disagree = new int[Q];
        chosen = new int[N];
        for (int q = 0; q < Q; q++) eps0[q] = EPS0.getOrDefault(kb.kinds[q].replace("off_", ""), 0.08);
        reset();
    }

    /** מאתחל הכל לפי ויקינתונים - מוחק את כל מה שנלמד */
    public void reset() {
        float yes = (float) Math.log(P_MATCH / (1 - P_MATCH));
        for (int i = 0; i < N; i++) {
            for (int q = 0; q < Q; q++) {
                int k = i * Q + q;
                byte f = kb.facts[i][q];
                setTheta(k, f == KnowledgeBase.YES ? yes : f == KnowledgeBase.NO ? -yes : 0f);
                changed[k] = false;
            }
            chosen[i] = 0;
        }
        java.util.Arrays.fill(agree, 0);
        java.util.Arrays.fill(disagree, 0);
        updateEpsAndBias();
    }

    private void setTheta(int k, float t) {
        t = Math.max(-MAX_THETA, Math.min(MAX_THETA, t));
        theta[k] = t;
        pTrue[k] = (float) sigmoid(t);
    }

    private void updateEpsAndBias() {
        for (int q = 0; q < Q; q++) {
            eps[q] = (disagree[q] + EPS_PRIOR_WEIGHT * eps0[q]) / (agree[q] + disagree[q] + EPS_PRIOR_WEIGHT);
        }
        for (int i = 0; i < N; i++) bias[i] = kb.logPrior[i] + Math.log(1 + chosen[i] / 3.0);
    }

    private static double sigmoid(double x) { return 1.0 / (1.0 + Math.exp(-x)); }

    /** לפי הרשת: מה הסיכוי שהשחקן יענה "כן" על שאלה q כשהוא חושב על אדם i (כולל טעויות) */
    public double probYes(int i, int q) {
        double p = pTrue[i * Q + q], e = eps[q];
        return (1 - e) * p + e * (1 - p);
    }

    /** כמה התשובה הזו מוסיפה (בלוגריתם) לציון של אדם i */
    public double weight(int i, int q, boolean yes) {
        double p = probYes(i, q);
        return Math.log(yes ? p : 1 - p);
    }

    /** שיעור הטעות שהרשת למדה לשאלה (לתצוגה ולבדיקות) */
    public double errorRate(int q) { return eps[q]; }

    /** softmax: הופך ציונים להסתברויות שסכומן 1 */
    public static double[] softmax(double[] z) {
        double max = Double.NEGATIVE_INFINITY;
        for (double v : z) max = Math.max(max, v);
        double sum = 0;
        double[] p = new double[z.length];
        for (int i = 0; i < z.length; i++) { p[i] = Math.exp(z[i] - max); sum += p[i]; }
        for (int i = 0; i < z.length; i++) p[i] /= sum;
        return p;
    }

    /** אימון על משחק אחד, אחרי שידוע על מי השחקן חשב */
    public void train(int target, List<Answer> answers) {
        for (Answer a : answers) {
            int q = a.question(), k = target * Q + q;
            // 2. אמינות השאלה: האם התשובה התאימה למה שהרשת הייתה בטוחה בו?
            double p = pTrue[k];
            if (p > 0.8 || p < 0.2) {
                if ((p > 0.5) == a.yes()) agree[q]++; else disagree[q]++;
            }
            // 1. הנוירון של האדם: מתקרב לתשובה שניתנה (הנגזרת של log-likelihood)
            double error = (a.yes() ? 1 : 0) - sigmoid(theta[k]);
            setTheta(k, (float) (theta[k] + LEARNING_RATE * error));
            changed[k] = true;
        }
        chosen[target]++;   // 3. על מי אנשים חושבים
        updateEpsAndBias();
    }

    // ---------- שמירה וטעינה של מה שהרשת למדה ----------

    public void save(File file) throws IOException {
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(new FileOutputStream(file)))) {
            out.writeInt(N);
            out.writeInt(Q);
            for (int k = 0; k < N * Q; k++) {
                if (!changed[k]) continue;
                out.writeInt(k);
                out.writeFloat(theta[k]);
            }
            out.writeInt(-1);
            for (int q = 0; q < Q; q++) { out.writeInt(agree[q]); out.writeInt(disagree[q]); }
            for (int i = 0; i < N; i++) if (chosen[i] > 0) { out.writeInt(i); out.writeInt(chosen[i]); }
            out.writeInt(-1);
        }
    }

    public void load(File file) throws IOException {
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(new FileInputStream(file)))) {
            if (in.readInt() != N || in.readInt() != Q) throw new IOException("קובץ הלמידה לא מתאים למאגר הנוכחי");
            int k;
            while ((k = in.readInt()) != -1) {
                setTheta(k, in.readFloat());
                changed[k] = true;
            }
            for (int q = 0; q < Q; q++) { agree[q] = in.readInt(); disagree[q] = in.readInt(); }
            int i;
            while ((i = in.readInt()) != -1) chosen[i] = in.readInt();
        }
        updateEpsAndBias();
    }

    /** תשובה אחת של השחקן: מספר השאלה, והאם ענה "כן" (true) או "לא" (false) */
    public record Answer(int question, boolean yes) { }
}
