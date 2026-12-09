package io.github.mimseo1.capstone;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

@Repository
class PitcherQueries {

    private static final String STATS = """
            ps.season_year, ps.teams, ps.pai, ps.original_pai, ps.era_plus, ps.fip_plus,
            ps.strikeouts_per_nine, ps.walks_per_nine, ps.home_runs_per_nine
            """;

    private final JdbcClient jdbc;

    PitcherQueries(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record RankedPitcher(long pitcherId, String name, SeasonRecord record) {
    }

    public record SeasonRecord(int season, List<String> teams, SeasonStats stats) {
    }

    public record RankingPage(int season, int page, int size, boolean hasNext, List<RankedPitcher> items) {
    }

    public record PitcherHistory(long pitcherId, String name, List<SeasonRecord> seasons) {
    }

    List<Integer> seasons() {
        return jdbc.sql("SELECT year FROM season ORDER BY year DESC").query(Integer.class).list();
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Optional<RankingPage> rankings(int season, String name, int page, int size) {
        if (jdbc.sql("SELECT year FROM season WHERE year = :season")
                .param("season", season).query(Integer.class).optional().isEmpty()) {
            return Optional.empty();
        }
        var fetched = jdbc.sql("""
                SELECT p.id, p.name, %s
                FROM pitcher_season ps
                JOIN pitcher p ON p.id = ps.pitcher_id
                WHERE ps.season_year = :season AND
                      (:name = '' OR strpos(lower(p.name), lower(:name)) > 0)
                ORDER BY ps.pai DESC, p.id ASC
                LIMIT :limit OFFSET :offset
                """.formatted(STATS))
                .param("season", season)
                .param("name", name.strip())
                .param("limit", size + 1)
                .param("offset", (long) page * size)
                .query((row, index) -> new RankedPitcher(
                        row.getLong("id"), row.getString("name"), seasonRecord(row)))
                .list();
        boolean hasNext = fetched.size() > size;
        var items = hasNext ? List.copyOf(fetched.subList(0, size)) : fetched;
        return Optional.of(new RankingPage(season, page, size, hasNext, items));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Optional<PitcherHistory> history(long pitcherId) {
        return jdbc.sql("SELECT name FROM pitcher WHERE id = :id")
                .param("id", pitcherId).query(String.class).optional()
                .map(name -> {
                    var seasons = jdbc.sql("""
                            SELECT %s
                            FROM pitcher_season ps
                            WHERE ps.pitcher_id = :id
                            ORDER BY ps.season_year DESC
                            """.formatted(STATS))
                            .param("id", pitcherId)
                            .query((row, index) -> seasonRecord(row))
                            .list();
                    return new PitcherHistory(pitcherId, name, seasons);
                });
    }

    private SeasonRecord seasonRecord(ResultSet row) throws SQLException {
        var teams = row.getArray("teams");
        try {
            return new SeasonRecord(row.getInt("season_year"), List.of((String[]) teams.getArray()),
                    new SeasonStats(row.getDouble("pai"), row.getDouble("original_pai"),
                            row.getDouble("era_plus"), row.getDouble("fip_plus"),
                            row.getDouble("strikeouts_per_nine"), row.getDouble("walks_per_nine"),
                            row.getDouble("home_runs_per_nine")));
        } finally {
            teams.free();
        }
    }
}
