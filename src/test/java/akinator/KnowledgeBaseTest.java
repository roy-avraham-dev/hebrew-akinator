package akinator;

import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.*;

public class KnowledgeBaseTest {

    private static KnowledgeBase kb;

    @BeforeClass
    public static void loadData() throws Exception {
        kb = new KnowledgeBase();
    }

    @Test
    public void loadsAllFiles() {
        assertTrue(kb.numPeople() > 9000);
        assertTrue(kb.numQuestions() > 200);
        assertEquals(kb.numPeople(), kb.facts.length);
        assertEquals(kb.numQuestions(), kb.facts[0].length);
    }

    @Test
    public void factsAreYesNoOrUnknown() {
        for (byte[] row : kb.facts) for (byte f : row) assertTrue(f >= 0 && f <= 2);
    }

    @Test
    public void findsNamesForgivingly() {
        int omer = kb.indexOf("עומר אדם");
        assertEquals(omer, kb.findPerson("  עומר  אדם "));
        assertEquals(kb.indexOf("אדם (זמר)"), kb.findPerson("אדם (זמר)"));
        assertEquals(-1, kb.findPerson("שם שלא קיים בכלל"));
    }

    @Test
    public void broadQuestionIsImpliedByNarrowOne() {
        boolean[][][] implied = kb.computeImplications();
        int singer = NeuralModelTest.questionIndexIn(kb, "האם הוא זמר?");
        int singerOrMusician = NeuralModelTest.questionIndexIn(kb, "האם הוא זמר או מוזיקאי?");
        assertTrue("אחרי 'כן' על זמר, לא צריך לשאול 'זמר או מוזיקאי'", implied[singer][1][singerOrMusician]);
        assertTrue("אחרי 'לא' על זמר או מוזיקאי, לא צריך לשאול 'זמר'", implied[singerOrMusician][0][singer]);
    }
}
