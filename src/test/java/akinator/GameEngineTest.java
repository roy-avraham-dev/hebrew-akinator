package akinator;

import org.junit.BeforeClass;
import org.junit.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.*;

public class GameEngineTest {

    private static KnowledgeBase kb;

    @BeforeClass
    public static void loadData() throws Exception {
        kb = new KnowledgeBase();
    }

    /** משחק שלם מול שחקן שעונה תמיד לפי המאגר. מחזיר את מספר השאלות, או -1 אם המחשב נכשל */
    private int play(String name, Set<String> askedTexts) {
        int target = kb.indexOf(name);
        GameEngine game = new GameEngine(kb, new NeuralModel(kb));
        while (!game.isOver()) {
            GameEngine.Step step = game.next();
            if (step.kind() == GameEngine.Kind.LOST) return -1;
            if (step.kind() == GameEngine.Kind.GUESS) {
                if (game.guessResult(step.index() == target)) return game.questionsUsed();
                continue;
            }
            askedTexts.add(step.text());
            byte fact = kb.facts[target][step.index()];
            game.answer(fact == KnowledgeBase.UNKNOWN ? null : fact == KnowledgeBase.YES);
        }
        return -1;
    }

    @Test
    public void guessesWellKnownPeopleWithinTheLimit() {
        for (String name : new String[]{"עומר אדם", "נועה קירל", "משה", "ליונל מסי", "פרעה (יציאת מצרים)"}) {
            int questions = play(name, new HashSet<>());
            assertTrue(name + " לא נוחש", questions > 0);
            assertTrue(name + " נוחש רק אחרי " + questions + " שאלות", questions <= 20);
        }
    }

    @Test
    public void neverAsksMoreThanThirtyQuestions() {
        GameEngine game = new GameEngine(kb, new NeuralModel(kb));
        while (!game.isOver()) {
            GameEngine.Step step = game.next();
            if (step.kind() == GameEngine.Kind.LOST) break;
            if (step.kind() == GameEngine.Kind.GUESS) game.guessResult(false);   // המחשב אף פעם לא צודק
            else game.answer(null);                                              // והשחקן אף פעם לא יודע
        }
        assertTrue(game.questionsUsed() <= GameEngine.MAX_QUESTIONS);
    }

    @Test
    public void doesNotAskDisabledQuestions() {
        Set<String> asked = new HashSet<>();
        for (String name : new String[]{"דונלד טראמפ", "אריק איינשטיין", "יוסיף סטלין"}) play(name, asked);
        for (int q = 0; q < kb.numQuestions(); q++) {
            if (kb.kinds[q].startsWith("off_")) assertFalse(kb.questions[q], asked.contains(kb.questions[q]));
        }
    }

    @Test(expected = IllegalStateException.class)
    public void answeringWithoutAQuestionIsAnError() {
        new GameEngine(kb, new NeuralModel(kb)).answer(true);
    }
}
