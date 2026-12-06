package akinator;

import java.util.Map;
import java.util.Random;

/**
 * בדיקה אוטומטית: מריץ הרבה משחקים מול "שחקן מדומה" ומודד את אחוזי ההצלחה.
 * השחקן המדומה בוחר אדם לפי מידת הפרסום שלו, ועונה כמו אדם אמיתי:
 * לפעמים "לא יודע", ולפעמים טועה.
 */
public class Simulator {

    /** כמה שחקן אמיתי טועה בכל סוג שאלה (הרשת לא יודעת את המספרים האלה - היא צריכה ללמוד אותם) */
    private static final Map<String, Double> PLAYER_ERRORS = Map.ofEntries(
            Map.entry("male", 0.005), Map.entry("alive", 0.02), Map.entry("bib", 0.01), Map.entry("world", 0.15),
            Map.entry("born_before", 0.08), Map.entry("born_after", 0.06), Map.entry("cat", 0.04), Map.entry("occ", 0.10),
            Map.entry("cit", 0.03), Map.entry("region", 0.04), Map.entry("grp", 0.08), Map.entry("comp", 0.05),
            Map.entry("story", 0.03), Map.entry("istory", 0.05), Map.entry("bibbook", 0.12), Map.entry("bibstory", 0.07),
            Map.entry("genre", 0.15), Map.entry("instr", 0.15), Map.entry("birth", 0.20), Map.entry("pos", 0.12),
            Map.entry("party", 0.10), Map.entry("spouse", 0.15), Map.entry("online", 0.04));

    /**
     * dontKnow  - כמה פעמים השחקן עונה "לא יודע"
     * mistake   - טעויות אקראיות (לחץ על הכפתור הלא נכון), בנוסף לטעויות שתלויות בסוג השאלה
     * wrongData - טעויות קבועות: מקומות שבהם המאגר עצמו שגוי, ולכן כל השחקנים "טועים" שם באותה צורה
     */
    public static void run(KnowledgeBase kb, NeuralModel model, int games, double dontKnow, double mistake, double wrongData, boolean learn) {
        Random rnd = new Random(42);
        int n = kb.numPeople();
        double[] cum = new double[n];
        double sum = 0;
        for (int i = 0; i < n; i++) { sum += Math.exp(kb.logPrior[i]); cum[i] = sum; }

        int wins = 0, by15 = 0, by20 = 0, totalQuestions = 0;
        for (int g = 0; g < games; g++) {
            int target = pick(cum, rnd.nextDouble() * sum);
            GameEngine game = new GameEngine(kb, model);
            boolean won = false;
            while (!game.isOver()) {
                GameEngine.Step step = game.next();
                if (step.kind() == GameEngine.Kind.LOST) break;
                if (step.kind() == GameEngine.Kind.GUESS) {
                    if (game.guessResult(step.index() == target)) won = true;
                    continue;
                }
                byte fact = kb.facts[target][step.index()];
                double r = rnd.nextDouble();
                if (fact == KnowledgeBase.UNKNOWN || r < dontKnow) {
                    game.answer(null);
                } else {
                    boolean yes = fact == KnowledgeBase.YES;
                    if (r < dontKnow + mistake) yes = !yes;
                    if (rnd.nextDouble() < PLAYER_ERRORS.getOrDefault(kb.kinds[step.index()], 0.08)) yes = !yes;
                    if (dataIsWrong(target, step.index(), wrongData)) yes = !yes;
                    game.answer(yes);
                }
            }
            if (won) {
                wins++;
                totalQuestions += game.questionsUsed();
                if (game.questionsUsed() <= 15) by15++;
                if (game.questionsUsed() <= 20) by20++;
            } else if (learn) {
                game.learnAfterLoss(target);
            }
        }
        System.out.printf("%d משחקים | הצלחה עד 30 שאלות: %.1f%% | עד 20: %.1f%% | עד 15: %.1f%% | שאלות בממוצע בניצחון: %.1f%n",
                games, 100.0 * wins / games, 100.0 * by20 / games, 100.0 * by15 / games,
                wins == 0 ? 0 : (double) totalQuestions / wins);
    }

    /** קובע באופן קבוע (לא אקראי) באילו זוגות אדם-שאלה המאגר שגוי */
    private static boolean dataIsWrong(int person, int question, double rate) {
        long h = person * 1_000_003L + question * 7_919L;
        h ^= (h >>> 13); h *= 0x5bd1e995L; h ^= (h >>> 15);
        return Math.floorMod(h, 1000) < rate * 1000;
    }

    private static int pick(double[] cum, double r) {
        int lo = 0, hi = cum.length - 1;
        while (lo < hi) {
            int mid = (lo + hi) / 2;
            if (cum[mid] < r) lo = mid + 1; else hi = mid;
        }
        return lo;
    }
}
