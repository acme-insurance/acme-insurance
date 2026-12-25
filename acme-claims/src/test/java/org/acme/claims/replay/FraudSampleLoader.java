package org.acme.claims.replay;

import java.nio.file.Path;

import io.quarkiverse.langchain4j.testing.evaluation.SampleLoader;
import io.quarkiverse.langchain4j.testing.evaluation.Samples;
import org.acme.claims.fraud.FraudAssessment;

/**
 * Turns an export of {@code GET /audit/agent-calls?actor=FraudAgent} into samples.
 */
public class FraudSampleLoader implements SampleLoader<FraudAssessment> {

    /**
     * The samples of an export and the number of entries that could not be read.
     *
     * @param samples one sample per readable entry, named after its claim id
     * @param skipped entries whose input or output could not be read
     */
    public record Export(Samples<FraudAssessment> samples, int skipped) {
    }

    /**
     * Reads an export file.
     *
     * @param file the JSON export
     * @return the samples and the skipped count
     */
    public Export read(Path file) {
        throw new UnsupportedOperationException();
    }

    @Override
    public boolean supports(String source) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Samples<FraudAssessment> load(String source, Class<FraudAssessment> type) {
        throw new UnsupportedOperationException();
    }
}
