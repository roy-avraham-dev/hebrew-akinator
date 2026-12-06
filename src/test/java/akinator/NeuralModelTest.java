package akinator;

import org.junit.BeforeClass;
import org.junit.Test;

import java.io.File;
import java.util.List;

import static org.junit.Assert.*;

public class NeuralModelTest {

    private static KnowledgeBase kb;

    @BeforeClass
    public static void loadData() throws Exception {
        kb = new KnowledgeBase();
    }

    @Test
    public void softmaxSumsToOne() {
        double[] p = NeuralModel.softmax(new double[]{1, 2, 3, -5});
        double sum = 0;
        for (double v : p) sum += v;
        assertEquals(1.0, sum, 1e-9);
        assertTrue(p[2] > p[1] && p[1] > p[0]);
    }

    @Test
    public void softmaxIsStableWithHugeNumbers() {
        double[] p = NeuralModel.softmax(new double[]{1000, 1001});
        assertFalse(Double.isNaN(p[0]));
        assertEquals(1 / (1 + Math.E), p[0], 1e-9);
    }

    @Test
    public void trainingMovesTheNeuronTowardTheAnswer() {
        NeuralModel m = new NeuralModel(kb);
        int person = kb.indexOf("עומר אדם"), composer = questionIndex("האם הוא מלחין?");
        double before = m.probYes(person, composer);
        for (int i = 0; i < 3; i++) m.train(person, List.of(new NeuralModel.Answer(composer, true)));
        assertTrue("אחרי שלושה משחקים שבהם ענו 'כן', ההסתברות צריכה לעלות", m.probYes(person, composer) > before);
    }

    @Test
    public void errorRateRisesWhenPlayersContradictTheData() {
        NeuralModel m = new NeuralModel(kb);
        int male = questionIndex("האם זה גבר?");
        double before = m.errorRate(male);
        for (int i = 0; i < 30; i++) {
            int man = kb.indexOf("ליונל מסי");
            m.train(man, List.of(new NeuralModel.Answer(male, false)));   // שחקנים "טועים" שוב ושוב
        }
        assertTrue(m.errorRate(male) > before);
    }

    @Test
    public void saveAndLoadRestoreEverythingThatWasLearned() throws Exception {
        NeuralModel m = new NeuralModel(kb);
        int person = kb.indexOf("נועה קירל"), q = questionIndex("האם הוא מלחין?");
        m.train(person, List.of(new NeuralModel.Answer(q, false)));
        File f = File.createTempFile("model", ".bin");
        f.deleteOnExit();
        m.save(f);

        NeuralModel loaded = new NeuralModel(kb);
        loaded.load(f);
        assertEquals(m.probYes(person, q), loaded.probYes(person, q), 1e-6);
        assertEquals(m.bias[person], loaded.bias[person], 1e-9);
        assertEquals(m.errorRate(q), loaded.errorRate(q), 1e-9);
    }

    @Test
    public void resetForgetsEverything() {
        NeuralModel fresh = new NeuralModel(kb), m = new NeuralModel(kb);
        int person = kb.indexOf("משה"), q = questionIndex("האם זה גבר?");
        m.train(person, List.of(new NeuralModel.Answer(q, false)));
        m.reset();
        assertEquals(fresh.probYes(person, q), m.probYes(person, q), 1e-9);
        assertEquals(fresh.bias[person], m.bias[person], 1e-9);
    }

    static int questionIndex(String text) {
        return questionIndexIn(kb, text);
    }

    static int questionIndexIn(KnowledgeBase base, String text) {
        for (int q = 0; q < base.numQuestions(); q++) if (base.questions[q].equals(text)) return q;
        throw new AssertionError("שאלה לא נמצאה: " + text);
    }
}
