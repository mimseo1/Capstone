package io.github.mimseo1.capstone;

public record SeasonStats(
        double pai,
        double originalPai,
        double eraPlus,
        double fipPlus,
        double strikeoutsPerNine,
        double walksPerNine,
        double homeRunsPerNine) {

    SeasonStats withPai(double optimizedPai) {
        return new SeasonStats(optimizedPai, originalPai, eraPlus, fipPlus,
                strikeoutsPerNine, walksPerNine, homeRunsPerNine);
    }
}
