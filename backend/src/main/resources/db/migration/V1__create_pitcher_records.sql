CREATE TABLE pitcher (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    source_key TEXT NOT NULL UNIQUE,
    name TEXT NOT NULL CHECK (btrim(name) <> '')
);

CREATE TABLE season (
    year SMALLINT PRIMARY KEY CHECK (year BETWEEN 1982 AND 9999)
);

CREATE TABLE pitcher_season (
    pitcher_id BIGINT NOT NULL REFERENCES pitcher(id),
    season_year SMALLINT NOT NULL REFERENCES season(year),
    teams TEXT[] NOT NULL CHECK (cardinality(teams) > 0),
    pai DOUBLE PRECISION NOT NULL,
    original_pai DOUBLE PRECISION NOT NULL,
    era_plus DOUBLE PRECISION NOT NULL,
    fip_plus DOUBLE PRECISION NOT NULL,
    strikeouts_per_nine DOUBLE PRECISION NOT NULL,
    walks_per_nine DOUBLE PRECISION NOT NULL,
    home_runs_per_nine DOUBLE PRECISION NOT NULL,
    PRIMARY KEY (pitcher_id, season_year)
);

CREATE INDEX pitcher_season_rank_order
    ON pitcher_season (season_year, pai DESC, pitcher_id ASC);
