package com.tripscout;

import java.util.Arrays;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class TripScoutApplication {
    public static void main(String[] args) {
        var app = new SpringApplication(TripScoutApplication.class);
        // One-off admin commands (--command=...) run without opening an HTTP port.
        if (Arrays.stream(args).anyMatch(a -> a.startsWith("--command="))) {
            app.setWebApplicationType(WebApplicationType.NONE);
        }
        app.run(args);
    }
}
