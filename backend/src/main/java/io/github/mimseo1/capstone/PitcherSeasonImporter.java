package io.github.mimseo1.capstone;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;

@Service
class PitcherSeasonImporter {

    private final JdbcClient jdbc;

    PitcherSeasonImporter(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public void importRecords(List<PitcherSeasonSource.Entry> records) {
        records.stream().mapToInt(record -> record.key().season()).distinct().sorted().forEach(season ->
                jdbc.sql("INSERT INTO season (year) VALUES (:year) ON CONFLICT (year) DO NOTHING")
                        .param("year", season)
                        .update());

        // All imports take locks on player records in the same order.
        var ordered = records.stream()
                .sorted(Comparator.comparing((PitcherSeasonSource.Entry entry) -> entry.key().sourceName())
                        .thenComparingInt(entry -> entry.key().season()))
                .toList();
        String previousName = null;
        long pitcherId = 0;
        for (var record : ordered) {
            String sourceName = record.key().sourceName();
            if (!sourceName.equals(previousName)) {
                pitcherId = jdbc.sql("""
                        INSERT INTO pitcher (source_key, name) VALUES (:sourceKey, :name)
                        ON CONFLICT (source_key) DO UPDATE SET name = EXCLUDED.name
                        RETURNING id
                        """)
                        .param("sourceKey", sourceName)
                        .param("name", sourceName)
                        .query(Long.class)
                        .single();
                previousName = sourceName;
            }
            upsertSeason(pitcherId, record);
        }
    }

    private void upsertSeason(long pitcherId, PitcherSeasonSource.Entry record) {
        var stats = record.stats();
        jdbc.sql("""
                INSERT INTO pitcher_season (
                    pitcher_id, season_year, teams, pai, original_pai, era_plus, fip_plus,
                    strikeouts_per_nine, walks_per_nine, home_runs_per_nine
                ) VALUES (:pitcher, :year, :teams, :pai, :originalPai, :eraPlus, :fipPlus, :k9, :bb9, :hr9)
                ON CONFLICT (pitcher_id, season_year) DO UPDATE SET
                    teams = EXCLUDED.teams, pai = EXCLUDED.pai, original_pai = EXCLUDED.original_pai,
                    era_plus = EXCLUDED.era_plus, fip_plus = EXCLUDED.fip_plus,
                    strikeouts_per_nine = EXCLUDED.strikeouts_per_nine,
                    walks_per_nine = EXCLUDED.walks_per_nine, home_runs_per_nine = EXCLUDED.home_runs_per_nine
                WHERE pitcher_season IS DISTINCT FROM EXCLUDED
                """)
                .param("pitcher", pitcherId)
                .param("year", record.key().season())
                .param("teams", record.teams().toArray(String[]::new))
                .param("pai", stats.pai())
                .param("originalPai", stats.originalPai())
                .param("eraPlus", stats.eraPlus())
                .param("fipPlus", stats.fipPlus())
                .param("k9", stats.strikeoutsPerNine())
                .param("bb9", stats.walksPerNine())
                .param("hr9", stats.homeRunsPerNine())
                .update();
    }
}
