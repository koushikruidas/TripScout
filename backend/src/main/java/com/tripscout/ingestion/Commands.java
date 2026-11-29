package com.tripscout.ingestion;

import com.tripscout.publication.Publisher;
import com.tripscout.publication.Reviews;
import com.tripscout.rating.GooglePlaceIds;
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
 *   --command=import-ananya-special [--from=<captureDir>]
 *   --command=import-sweet-happy [--from=<captureDir>]
 *   --command=unlist-operator --operator=<slug> --reason="..."   (unpublish, stop its sources; nothing deleted)
 *   --command=import-jatrik [--from=<captureDir>]
 *   --command=import-samrat [--from=<captureDir>]
 *   --command=import-himalayan-yatra [--from=<captureDir>]
 *   --command=import-wonder-vision [--from=<captureDir>]
 *   --command=import-rocky [--from=<captureDir>]
 *   --command=import-kinghills [--from=<captureDir>]
 *   --command=import-southern [--from=<captureDir>]
 *   --command=reviews                                   (list open items)
 *   --command=review --id=<id> --action=resolve|dismiss|accept-price
 *   --command=reprocess --document="<file name>"        (re-apply rules; no Drive or model call)
 *   --command=approve --slug=<slug> [--slug=...]
 *   --command=set-google-place --operator=<slug> --place-id=<id>   (check the listing on Google Maps first)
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
    private final AnanyaSpecialImporter ananya;
    private final DiscoverIndiaImporter discoverIndia;
    private final Publisher publisher;

    private final GooglePlaceIds placeIds;
    private final SweetHappyImporter sweetHappy;
    private final JatrikImporter jatrik;
    private final SamratImporter samrat;
    private final HimalayanYatraImporter himalayan;
    private final WonderVisionImporter wonderVision;
    private final RockyImporter rocky;
    private final KinghillsImporter kinghills;
    private final SouthernImporter southern;

    Commands(IngestService ingest, Drive drive, Publisher publisher, SourceCheck sourceCheck, Reviews reviews,
             KunduSpecialImporter kundu, WebPages web, DiscoverIndiaImporter discoverIndia, Translations translations,
             AnanyaSpecialImporter ananya, GooglePlaceIds placeIds, SweetHappyImporter sweetHappy, JatrikImporter jatrik, SamratImporter samrat, HimalayanYatraImporter himalayan, WonderVisionImporter wonderVision, RockyImporter rocky, KinghillsImporter kinghills, SouthernImporter southern) {
        this.kinghills = kinghills;
        this.southern = southern;
        this.rocky = rocky;
        this.wonderVision = wonderVision;
        this.samrat = samrat;
        this.himalayan = himalayan;
        this.jatrik = jatrik;
        this.sweetHappy = sweetHappy;
        this.placeIds = placeIds;
        this.ananya = ananya;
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
            case "import-ananya-special" -> {
                if (!args.containsOption("from")) {
                    ananya.run(web);
                    break;
                }
                var pages = new java.util.LinkedHashMap<String, String>();
                try (var files = Files.list(Path.of(one(args, "from")))) {
                    for (Path f : files.filter(p -> p.getFileName().toString().startsWith("tour--")).sorted().toList()) {
                        String slug = f.getFileName().toString().replaceAll("^tour--|\\.html$", "");
                        pages.put("https://ananyaspecial.com/tour/" + slug + "/", Files.readString(f));
                    }
                }
                ananya.run(pages);
            }
            case "import-sweet-happy" -> {
                if (!args.containsOption("from")) {
                    sweetHappy.run(web);
                    break;
                }
                Path dir = Path.of(one(args, "from"));
                var pages = new java.util.LinkedHashMap<String, String>();
                try (var files = Files.list(dir)) {
                    for (Path f : files.filter(p -> p.getFileName().toString().startsWith("tour--")).sorted().toList()) {
                        String slug = f.getFileName().toString().replaceAll("^tour--|\\.html$", "");
                        pages.put("https://sweethappyjourney.com/tour/" + slug, Files.readString(f));
                    }
                }
                sweetHappy.run(Files.readString(dir.resolve("home.html")), pages);
            }
            case "unlist-operator" -> log.info("Unlisted {}: {} tours", one(args, "operator"),
                    publisher.unlistOperator(one(args, "operator"), one(args, "reason"), "admin-cli"));
            case "import-jatrik" -> {
                if (!args.containsOption("from")) {
                    jatrik.run(web);
                    break;
                }
                var pages = new java.util.LinkedHashMap<String, String>();
                try (var files = Files.list(Path.of(one(args, "from")))) {
                    for (Path f : files.filter(p -> p.getFileName().toString().startsWith("package_details")).sorted().toList()) {
                        String id = f.getFileName().toString().replaceAll("^package_details_php_tour_|\\.html$", "").replace('_', '=');
                        pages.put("https://www.jatriktravel.com/package-details.php?tour=" + id, Files.readString(f));
                    }
                }
                jatrik.run(pages);
            }
            case "import-samrat" -> {
                if (!args.containsOption("from")) {
                    samrat.run(web);
                    break;
                }
                Path dir = Path.of(one(args, "from"));
                samrat.run(Files.readString(dir.resolve("packages.html")), Files.readString(dir.resolve("terms.html")),
                        Files.readString(dir.resolve("leaflet.html")));
            }
            case "import-himalayan-yatra" -> {
                if (!args.containsOption("from")) {
                    himalayan.run(web);
                    break;
                }
                var pages = new java.util.LinkedHashMap<String, String>();
                try (var files = Files.list(Path.of(one(args, "from")))) {
                    for (Path f : files.filter(p -> !p.getFileName().toString().startsWith("fixed")).sorted().toList()) {
                        pages.put("https://www.himalayan-yatra.com/tour/" + f.getFileName().toString().replace(".html", ""), Files.readString(f));
                    }
                }
                himalayan.run(pages);
            }
            case "import-wonder-vision" -> {
                if (!args.containsOption("from")) {
                    wonderVision.run(web);
                    break;
                }
                var pages = new java.util.LinkedHashMap<String, String>();
                try (var files = Files.list(Path.of(one(args, "from")))) {
                    for (Path f : files.filter(p -> p.getFileName().toString().startsWith("tour--")).sorted().toList()) {
                        String slug = f.getFileName().toString().replaceAll("^tour--|\\.html$", "");
                        // "category__slug" for pages outside the India section.
                        String path = slug.contains("__") ? slug.replace("__", "/") : "incredible-india/" + slug;
                        pages.put("https://wondervision.in/package/" + path + "/", Files.readString(f));
                    }
                }
                wonderVision.run(pages);
            }
            case "import-rocky" -> {
                if (!args.containsOption("from")) {
                    rocky.run(web);
                    break;
                }
                Path dir = Path.of(one(args, "from"));
                var pages = new java.util.LinkedHashMap<String, String>();
                try (var files = Files.list(dir)) {
                    for (Path f : files.filter(p -> p.getFileName().toString().startsWith("tour--")).sorted().toList()) {
                        String slug = f.getFileName().toString().replaceAll("^tour--|\\.html$", "");
                        pages.put("https://rockytourandtravels.com/tour/" + slug + "/", Files.readString(f));
                    }
                }
                rocky.run(pages, Files.readString(dir.resolve("terms-and-condition.html")));
            }
            case "import-kinghills" -> {
                if (args.containsOption("from")) kinghills.run(saved(Path.of(one(args, "from")), "https://www.kinghillstravels.com/group-tours/"));
                else kinghills.run(web);
            }
            case "import-southern" -> {
                if (args.containsOption("from")) southern.run(saved(Path.of(one(args, "from")), "https://www.southerntravelsindia.com/Fixed-Departure-Itinerary-"));
                else southern.run(web);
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
            case "set-google-place" -> {
                placeIds.set(one(args, "operator"), one(args, "place-id"), "admin-cli");
                log.info("Google place ID set for {}", one(args, "operator"));
            }
            default -> throw new IllegalArgumentException("Unknown command: " + command);
        }
    }

    /** Saved "tour--<slug>.html" files, keyed by the address they came from. */
    private static java.util.Map<String, String> saved(Path dir, String prefix) throws java.io.IOException {
        var pages = new java.util.LinkedHashMap<String, String>();
        try (var files = Files.list(dir)) {
            for (Path f : files.filter(p -> p.getFileName().toString().startsWith("tour--")).sorted().toList()) {
                pages.put(prefix + f.getFileName().toString().replaceAll("^tour--|\\.html$", ""), Files.readString(f));
            }
        }
        return pages;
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
