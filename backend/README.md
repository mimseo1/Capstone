# KBO 투수 기록 API

Java 21, Spring Boot, PostgreSQL로 시즌별 PAI 순위와 선수의 시즌 이력을 조회한다. 저장소에 포함된 1982–2024년 시뮬레이션 결과 CSV 두 개에서 PAI와 투수 지표를, 엑셀의 `투수보정` 시트에서 소속팀을 읽는다.

## 실행

JDK 21과 Docker Compose가 필요하다. `JAVA_HOME`이 설정돼 있다면 JDK 21을 가리키는지 확인한다. 저장소 루트에서 시작한다.

```sh
cd backend
docker compose up -d --wait
./mvnw verify
```

`verify`는 Testcontainers로 테스트 전용 PostgreSQL을 시작해 순위·선수 이력 API, 동점 페이지 순서, 동일 시즌 재적재, 실패 시 트랜잭션 롤백을 확인한다. Compose의 개발 DB에는 테스트 데이터가 적재되지 않는다.

아래 명령으로 개발 DB에 기록을 적재한 뒤 API를 시작한다.

```sh
java -jar target/capstone-api-0.1.0-SNAPSHOT.jar \
  --spring.main.web-application-type=none --capstone.import.enabled=true
java -jar target/capstone-api-0.1.0-SNAPSHOT.jar
```

적재 시 `--capstone.import.season=2024`를 추가하면 해당 연도만 적재한다. 다른 위치에서 적재할 때는 `--capstone.data-dir=/path/to/Capstone`으로 원본 데이터 경로를 지정한다. 별도 PostgreSQL을 사용한다면 `CAPSTONE_DB_URL`, `CAPSTONE_DB_USER`, `CAPSTONE_DB_PASSWORD`를 설정한다. Compose 기본값은 로컬 개발용이다. 데이터는 Compose 볼륨에 저장된다.

다른 터미널의 저장소 루트에서 Streamlit 랭킹 화면을 API에 연결한다.

```sh
python -m pip install -r requirements.txt
CAPSTONE_API_URL=http://127.0.0.1:8090 python -m streamlit run app.py
```

`CAPSTONE_API_URL`을 설정하면 Streamlit이 시즌 목록과 랭킹을 API에서 가져온다. API 연결에 실패하면 랭킹 화면에 오류를 표시한다. 환경 변수를 비워 두면 기존 파일 기반 모드로 실행된다.

## 조회 API

| 메서드 및 경로 | 응답 |
| --- | --- |
| `GET /api/seasons` | 적재된 시즌의 배열. 최신 시즌부터 반환한다. |
| `GET /api/seasons/{season}/rankings` | `items`, `page`, `size`, `hasNext`를 포함하는 순위 페이지. `name`은 선수명 부분 검색, `page`는 0부터 시작, `size`는 기본 50개, 최대 100개다. |
| `GET /api/pitchers/{pitcherId}/seasons` | 순위 결과에 포함된 `pitcherId`로 선수의 시즌 기록을 조회한다. 최신 시즌부터 반환한다. |

PAI 내림차순으로 정렬하며 동점이면 선수 ID 오름차순으로 정렬한다. 같은 데이터에 대한 페이지 경계는 이 순서를 따른다. 적재로 순위 데이터가 바뀌면 페이지 간 경계도 바뀔 수 있다. 존재하지 않는 시즌과 선수는 404, 유효하지 않은 입력은 400을 반환한다. 검색 결과가 없거나 페이지 범위를 넘기면 빈 `items`를 반환한다.

```sh
curl 'http://127.0.0.1:8090/api/seasons/2024/rankings?page=0&size=5'
curl -G 'http://127.0.0.1:8090/api/seasons/2024/rankings' \
  --data-urlencode 'name=류현진'
# 순위 응답에서 받은 선수 ID로 조회
curl 'http://127.0.0.1:8090/api/pitchers/1/seasons'
```

## 선수 식별과 재적재

- `pitcher.id`는 API에서 사용하는 DB 발급 ID다. 현재 자료에 공식 선수 ID가 없어, 적재 시에는 소스의 선수명 표기를 보존한 `source_key`로 연결한다. 예를 들어 접미사 `B`가 붙은 표기는 별도 선수로 취급한다. 원본이 동일 표기의 두 선수를 구분하지 못하는 경우, 공식 선수 ID 또는 수작업 매핑이 필요하다.
- `pitcher_season`의 기본 키는 `(pitcher_id, season_year)`다. 이적 시즌처럼 입력에 같은 선수·시즌 행이 반복되면 지표가 일치하는 행을 합치고 소속팀은 중복 없이 기록한다. 지표가 충돌하거나 데이터 파일 간 선수·시즌 키가 일치하지 않으면 적재를 중단한다.
- 적재는 PostgreSQL의 `ON CONFLICT`와 트랜잭션을 사용한다. 같은 선수와 시즌을 재적재하면 기존 ID와 기록 수가 유지되고, 지표나 팀 목록이 바뀌면 해당 기록을 갱신한다. 입력 파일에서 빠진 기존 기록은 보존한다.
