package akinator;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * מאגר הידע: האנשים, השאלות, והתשובה ה"נכונה" לכל שאלה על כל אדם.
 * הנתונים נשלפו מויקינתונים (Wikidata) ונשמרו בשלושה קבצי טקסט פשוטים.
 */
public class KnowledgeBase {

    public static final byte NO = 0, YES = 1, UNKNOWN = 2;

    public final String[] names;        // שם כל אדם
    public final double[] logPrior;     // עד כמה סביר מראש שיבחרו בו (לפי פרסום וצפיות בויקיפדיה העברית)
    public final String[] questions;    // נוסח השאלות
    public final String[] kinds;        // סוג השאלה (למשל born_before - שאלות על שנת לידה)
    public final byte[][] facts;        // facts[אדם][שאלה] = כן / לא / לא ידוע

    public KnowledgeBase() throws IOException {
        List<String[]> people = readTsv("/data/people.tsv");
        List<String[]> qs = readTsv("/data/questions.tsv");

        names = new String[people.size()];
        logPrior = new double[people.size()];
        for (int i = 0; i < people.size(); i++) {
            logPrior[i] = Double.parseDouble(people.get(i)[2]);
            names[i] = people.get(i)[3];
        }

        questions = new String[qs.size()];
        kinds = new String[qs.size()];
        for (int q = 0; q < qs.size(); q++) {
            kinds[q] = qs.get(q)[1];
            questions[q] = qs.get(q)[2];
        }

        facts = new byte[names.length][];
        List<String> rows = readLines("/data/answers.txt");
        for (int i = 0; i < names.length; i++) {
            String row = rows.get(i);
            facts[i] = new byte[questions.length];
            for (int q = 0; q < questions.length; q++) {
                facts[i][q] = (byte) (row.charAt(q) - '0');
            }
        }
    }

    /**
     * מוצא שאלות כפולות - כאלה שהתשובה עליהן כבר נובעת מתשובה קודמת.
     * שאלה "רחבה" ושאלה "צרה" שמוכלת בה, למשל "זמר" ו"זמר או מוזיקאי":
     *   - אם ענו "כן" על הצרה ("זמר") - ברור שהתשובה על הרחבה היא "כן".
     *   - אם ענו "לא" על הרחבה ("זמר או מוזיקאי") - ברור שהתשובה על הצרה היא "לא".
     * implied[q1][תשובה][q2] = true אם אחרי התשובה הזו על q1, אין טעם לשאול את q2.
     */
    public boolean[][][] computeImplications() {
        int Q = questions.length, words = (names.length + 63) / 64;
        long[][] yes = new long[Q][words];
        int[] yesCount = new int[Q];
        for (int i = 0; i < names.length; i++) {
            for (int q = 0; q < Q; q++) {
                if (facts[i][q] == YES) { yes[q][i >> 6] |= 1L << (i & 63); yesCount[q]++; }
            }
        }
        boolean[][][] implied = new boolean[Q][2][Q];
        for (int narrow = 0; narrow < Q; narrow++) {
            for (int wide = 0; wide < Q; wide++) {
                if (narrow == wide || yesCount[narrow] < 10) continue;
                int both = countAnd(yes[narrow], yes[wide]);
                if (both >= 0.98 * yesCount[narrow]) {           // כמעט כל מי שעונה "כן" על הצרה, עונה "כן" גם על הרחבה
                    implied[narrow][1][wide] = true;             // "כן" על הצרה  ->  הרחבה כבר ידועה
                    implied[wide][0][narrow] = true;             // "לא" על הרחבה ->  הצרה כבר ידועה
                }
            }
        }
        return implied;
    }

    private static int countAnd(long[] a, long[] b) {
        int c = 0;
        for (int k = 0; k < a.length; k++) c += Long.bitCount(a[k] & b[k]);
        return c;
    }

    public int numPeople() { return names.length; }

    public int numQuestions() { return questions.length; }

    public int indexOf(String name) {
        for (int i = 0; i < names.length; i++) {
            if (names[i].equals(name)) return i;
        }
        return -1;
    }

    /**
     * חיפוש סלחני של שם שהמשתמש הקליד: מתעלם מרווחים, ממקפים, מגרשיים ומהסבר בסוגריים.
     * למשל "אדם" ימצא את "אדם (זמר)". אם יש כמה התאמות - מחזיר את המפורסם מביניהם.
     */
    public int findPerson(String typed) {
        int exact = indexOf(typed.trim());
        if (exact >= 0) return exact;
        String key = normalize(typed);
        if (key.isEmpty()) return -1;
        int best = -1;
        for (int i = 0; i < names.length; i++) {
            String n = normalize(names[i]), base = normalize(names[i].replaceAll("\\(.*?\\)", ""));
            if (n.equals(key) || base.equals(key)) {
                if (best < 0 || logPrior[i] > logPrior[best]) best = i;
            }
        }
        return best;
    }

    private static String normalize(String s) {
        return s.replaceAll("[\\s\\-־'\"׳״]", "").trim();
    }

    private static List<String[]> readTsv(String path) throws IOException {
        List<String[]> out = new ArrayList<>();
        for (String line : readLines(path)) out.add(line.split("\t"));
        return out;
    }

    /** קורא קובץ מתוך תיקיית המשאבים, ומדלג על שורות הערה שמתחילות ב־# */
    private static List<String> readLines(String path) throws IOException {
        InputStream in = KnowledgeBase.class.getResourceAsStream(path);
        if (in == null) throw new IOException("קובץ נתונים חסר: " + path);
        List<String> out = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (!line.isEmpty() && !line.startsWith("#")) out.add(line);
            }
        }
        return out;
    }
}
