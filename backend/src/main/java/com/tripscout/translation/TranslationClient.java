package com.tripscout.translation;

import java.util.List;

public interface TranslationClient {
    /** @return Bengali text per input, in the same order; null where none was returned */
    List<String> toBengali(List<String> texts);

    String modelId();
}
