# TripScout backend (first vertical slice)

Spring Boot 3.5, Java 21 bytecode, PostgreSQL 16. The API contract is `../contracts/openapi.yaml`.

```bash
docker compose -f ../deploy/docker-compose.yml up -d --wait     # dev database on 127.0.0.1:5433
./gradlew build                                                  # unit, golden, modularity, integration (needs Docker)
export GOOGLE_DRIVE_API_KEY="$(sed -n 's/^GOOGLE_DRIVE_API_KEY=//p' ../.env)"
J=build/libs/tripscout-backend-0.1.0-SNAPSHOT.jar
java -jar $J --command=ingest-drive --operator="Dolphin Travels" --folder=<folderId> --file-id=<id>   # one --file-id per allow-listed file
java -jar $J --command=approve --slug=<slug>                     # probation approval
# API browser (Swagger UI) while the server runs: http://127.0.0.1:8080/swagger-ui.html
java -jar $J                                                     # public API on 127.0.0.1:8080 + nightly check at 02:00 IST
./nightly-check.sh                                               # run the source check once, now
java -jar $J --command=reviews                                   # list flagged items
java -jar $J --command=review --id=<id> --action=resolve|dismiss|accept-price
java -jar $J --command=reprocess --document="<file name>"          # re-apply rules to a stored reading (no Drive/model)
```
**Scheduling.** The server runs the check itself while it is running (the key must be exported before starting it). To use system cron instead, start the server with `TRIPSCOUT_CHECK_ENABLED=false` and add:
```
0 2 * * * /Users/koushikruidas/Documents/projects/TripScout/backend/nightly-check.sh >> $HOME/tripscout-check.log 2>&1
```
The default LLM provider is the local `claude` CLI (hand-run development only). `TRIPSCOUT_LLM_PROVIDER=replay` replays recorded responses.
The golden test needs the git-ignored files in `../fixtures/`; without them it is skipped.
