package com.tripscout.publicapi;

import com.tripscout.publicapi.generated.model.ItineraryDay;
import com.tripscout.publicapi.generated.model.OnRequestTour;
import com.tripscout.publicapi.generated.model.PackageDetail;
import com.tripscout.publicapi.generated.model.PlaceRef;
import com.tripscout.publicapi.generated.model.SearchItem;
import com.tripscout.translation.Translations;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Swaps in Bengali where it exists; anything without an accepted translation stays as published. */
@Component
class Localiser {
    private final Translations translations;

    Localiser(Translations translations) {
        this.translations = translations;
    }

    void search(List<SearchItem> items) {
        var texts = new ArrayList<String>();
        items.forEach(i -> {
            texts.add(i.getName());
            texts.add(i.getOperatorName());
            if (i.getTwinPrice() != null) texts.add(i.getTwinPrice().getTransportNote());
            if (i.getNextTwinPrice() != null) texts.add(i.getNextTwinPrice().getTransportNote());
        });
        var bn = translations.bengali(texts);
        items.forEach(i -> {
            i.setName(pick(bn, i.getName()));
            i.setOperatorName(pick(bn, i.getOperatorName()));
            i.setDestination(places(i.getPlaces(), i.getDestination()));
            for (var price : new com.tripscout.publicapi.generated.model.TwinPrice[] {i.getTwinPrice(), i.getNextTwinPrice()}) {
                if (price != null && price.getTransportNote() != null) price.setTransportNote(pick(bn, price.getTransportNote()));
            }
        });
    }

    void onRequest(List<OnRequestTour> tours) {
        var texts = new ArrayList<String>();
        tours.forEach(t -> {
            texts.add(t.getName());
            texts.add(t.getOperatorName());
        });
        var bn = translations.bengali(texts);
        tours.forEach(t -> {
            t.setName(pick(bn, t.getName()));
            t.setOperatorName(pick(bn, t.getOperatorName()));
            places(t.getPlaces(), null);
        });
    }

    void detail(PackageDetail d) {
        var texts = new ArrayList<>(List.of(d.getName(), d.getOperatorName()));
        d.getItinerary().forEach(day -> {
            texts.add(day.getDescription());
            texts.add(day.getNightStay());
        });
        texts.addAll(d.getInclusions());
        texts.addAll(d.getExclusions());
        d.getFares().forEach(f -> texts.add(f.getTransportNote()));
        var bn = translations.bengali(texts);
        d.getFares().stream().filter(f -> f.getTransportNote() != null).forEach(f -> f.setTransportNote(pick(bn, f.getTransportNote())));
        d.setName(pick(bn, d.getName()));
        d.setOperatorName(pick(bn, d.getOperatorName()));
        for (ItineraryDay day : d.getItinerary()) {
            day.setDescription(pick(bn, day.getDescription()));
            if (day.getNightStay() != null) day.setNightStay(pick(bn, day.getNightStay()));
        }
        d.setInclusions(d.getInclusions().stream().map(x -> pick(bn, x)).toList());
        d.setExclusions(d.getExclusions().stream().map(x -> pick(bn, x)).toList());
        d.setDestination(places(d.getPlaces(), d.getDestination()));
    }

    String name(String text) {
        return pick(translations.bengali(List.of(text)), text);
    }

    private static String places(List<PlaceRef> places, String destination) {
        String result = destination;
        if (places != null) {
            for (PlaceRef p : places) {
                if (p.getNameBn() == null) continue;
                if (p.getName().equals(destination)) result = p.getNameBn();
                p.setName(p.getNameBn());
            }
        }
        return result;
    }

    private static String pick(Map<String, String> translated, String text) {
        return translated.getOrDefault(text, text);
    }
}
