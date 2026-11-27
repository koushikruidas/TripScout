package com.tripscout.ingestion;

import com.tripscout.publication.Publisher;
import com.tripscout.publication.Reviews;
import com.tripscout.translation.Translations;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Local admin commands until the authenticated admin API exists (M1). Documents are always named one by one.
 *   --command=ingest-drive --operator="Dolphin Travels" --folder=<id> --file-id=<id> [--file-id=...]
 *   --command=ingest-files --operator="Dolphin Travels" --file=<pdf> [--file=...]
 *   --command=check-sources        (the nightly check, run now)
 *   --command=import-kundu-special [--from=<captureDir>]
 *   --command=import-discover-india [--from=<pdf>]
 *   --command=translate                                 (Bengali for anything new)
 *   --command=reviews                                   (list open items)
 *   --command=review --id=<id> --action=resolve|dismiss|accept-price
 *   --command=reprocess --document="<file name>"        (re-apply rules; no Drive or model call)
 *   --command=approve --slug=<slug> [--slug=...]
 */
@Component
class Commands implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(Commands.class);
    private final IngestService ingest;
    private final Drive drive;
    private final SourceCheck sourceCheck;
    private final Reviews reviews;
    private final KunduSpecialImporter kundu;
    private final WebPages web;
    private final Translations translations;
    private final DiscoverIndiaImporter discoverIndia;
    private final Publisher publisher;

    Commands(IngestService ingest, Drive drive, Publisher publisher, SourceCheck sourceCheck, Reviews reviews,
             KunduSpecialImporter kundu, WebPages web, DiscoverIndiaImporter discoverIndia, Translations translations) {
        this.translations = translations;
        this.discoverIndia = discoverIndia;
        this.kundu = kundu;
        this.web = web;
        this.reviews = reviews;
        this.sourceCheck = sourceCheck;
        this.ingest = ingest;
        this.drive = drive;
        this.publisher = publisher;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        if (!args.containsOption("command")) return;
        String command = one(args, "command");
        switch (command) {
            case "ingest-drive" -> {
                for (String id : args.getOptionValues("file-id")) {
                    report(() -> ingest.ingest(one(args, "operator"), "GOOGLE_DRIVE_FOLDER", one(args, "folder"), drive.fetch(id)), id);
                }
            }
            case "ingest-files" -> {
                for (String file : args.getOptionValues("file")) {
                    Path path = Path.of(file);
                    String name = path.getFileName().toString();
                    report(() -> ingest.ingest(one(args, "operator"), "MANUAL_UPLOAD", "manual:" + one(args, "operator"),
                            new IngestService.Document(name, name, null, Files.readAllBytes(path))), name);
                }
            }
            case "check-sources" -> sourceCheck.checkAll();
            case "import-kundu-special" -> kundu.run(args.containsOption("from") ? captured(Path.of(one(args, "from"))) : web);
            case "import-discover-india" -> {
                if (args.containsOption("from")) discoverIndia.run(Files.readAllBytes(Path.of(one(args, "from"))));
                else discoverIndia.run(web);
            }
            case "translate" -> log.info("{}", translations.translatePending());
            case "reprocess" -> {
                for (String name : args.getOptionValues("document")) report(() -> ingest.reprocess(name), name);
            }
            case "reviews" -> reviews.open().forEach(i -> log.info("{}  {}  {}  {}  {}", i.id(), i.severity(), i.kind(),
                    i.slug() == null ? "-" : i.slug(), i.detail()));
            case "review" -> {
                var action = Reviews.Action.valueOf(one(args, "action").toUpperCase().replace('-', '_'));
                for (String id : args.getOptionValues("id")) {
                    reviews.act(id, action, "admin-cli");
                    log.info("{} {}", action, id);
                }
            }
            case "approve" -> {
                for (String slug : args.getOptionValues("slug")) log.info("Published: {}", publisher.approve(slug, "admin-cli"));
            }
            default -> throw new IllegalArgumentException("Unknown command: " + command);
        }
    }

    /** Pages saved earlier (see fixtures/captures), so that rules can be re-tried without asking the site again. */
    private static WebPages captured(Path dir) {
        return url -> {
            String path = url.replaceFirst("^https://[^/]+/", "").replaceAll("/$", "");
            String file = path.startsWith("tour/") ? "tour--" + path.substring(5) : path.equals("rules-and-regulations") ? "rules" : path;
            return Files.readString(dir.resolve(file + ".html"));
        };
    }

    private interface Task {
        IngestService.Result run() throws Exception;
    }

    /** One bad document never stops the others, and never changes published data. */
    private void report(Task task, String label) {
        try {
            var r = task.run();
            log.info("{} -> {} {} {}", r.document(), r.status(), r.slug() == null ? "" : r.slug(), r.reasons());
        } catch (Exception e) {
            log.error("{} -> FAILED: {}", label, e.getMessage());
        }
    }

    private static String one(ApplicationArguments args, String name) {
        List<String> values = args.getOptionValues(name);
        if (values == null || values.isEmpty()) throw new IllegalArgumentException("Missing --" + name);
        return values.getFirst();
    }
}
