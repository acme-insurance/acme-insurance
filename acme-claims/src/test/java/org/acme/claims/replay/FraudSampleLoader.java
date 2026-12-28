package org.acme.claims.replay;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import io.quarkiverse.langchain4j.testing.evaluation.EvaluationSample;
import io.quarkiverse.langchain4j.testing.evaluation.Parameters;
import io.quarkiverse.langchain4j.testing.evaluation.SampleLoadException;
import io.quarkiverse.langchain4j.testing.evaluation.SampleLoader;
import io.quarkiverse.langchain4j.testing.evaluation.Samples;
import org.acme.claims.fraud.FraudAssessment;
import org.acme.claims.fraud.FraudCase;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Turns an export of {@code GET /audit/agent-calls?actor=FraudAgent} into samples.
 */
public class FraudSampleLoader implements SampleLoader<FraudAssessment> {

    private static final ObjectMapper MAPPER = new ObjectMapper();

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
        JsonNode entries;
        try {
            entries = MAPPER.readTree(file.toFile());
        } catch (JacksonException e) {
            throw new SampleLoadException("The export is not valid JSON: " + file, e);
        }
        if (!entries.isArray()) {
            throw new SampleLoadException("The export must be a JSON array: " + file);
        }
        List<EvaluationSample<FraudAssessment>> samples = new ArrayList<>();
        int skipped = 0;
        for (JsonNode entry : entries) {
            try {
                samples.add(sample(entry));
            } catch (JacksonException | IllegalArgumentException e) {
                skipped++;
            }
        }
        return new Export(new Samples<>(samples), skipped);
    }

    private static EvaluationSample<FraudAssessment> sample(JsonNode entry) {
        UUID claimId = UUID.fromString(entry.path("subject").asString());
        JsonNode details = entry.path("details");
        JsonNode inputNode = details.path("input");
        if (inputNode instanceof ObjectNode object && !object.has("estimateSteersModel")) {
            // Entries written before the field existed: the estimate did not steer the model.
            object.put("estimateSteersModel", false);
        }
        FraudCase input = MAPPER.treeToValue(inputNode, FraudCase.class);
        FraudAssessment output = MAPPER.treeToValue(details.path("output"), FraudAssessment.class);
        if (input == null || output == null || output.level() == null) {
            throw new IllegalArgumentException("Input or output missing");
        }
        return EvaluationSample.<FraudAssessment> builder().withName(claimId.toString())
                .withParameters(Parameters.of(input, claimId)).withExpectedOutput(output).build();
    }

    @Override
    public boolean supports(String source) {
        return source.endsWith(".json");
    }

    @Override
    public Samples<FraudAssessment> load(String source, Class<FraudAssessment> type) {
        return read(Path.of(source)).samples();
    }
}
