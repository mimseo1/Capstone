package io.github.mimseo1.capstone;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.nio.file.Path;

@Component
@ConditionalOnProperty(name = "capstone.import.enabled", havingValue = "true")
class ImportCommand implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ImportCommand.class);

    private final PitcherSeasonSource source;
    private final PitcherSeasonImporter importer;
    private final Path dataDir;
    private final Integer season;

    ImportCommand(PitcherSeasonSource source, PitcherSeasonImporter importer,
                  @Value("${capstone.data-dir}") Path dataDir,
                  @Value("${capstone.import.season:}") Integer season) {
        this.source = source;
        this.importer = importer;
        this.dataDir = dataDir;
        this.season = season;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        var records = source.read(dataDir, season);
        importer.importRecords(records);
        log.info("Imported {} pitcher-season records{}", records.size(),
                season == null ? "" : " for " + season);
    }
}
