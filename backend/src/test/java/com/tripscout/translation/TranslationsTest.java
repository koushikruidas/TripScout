package com.tripscout.translation;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TranslationsTest {
    @Test
    void numbersMustSurviveTranslation() {
        String source = "Dep. Howrah by 12307 at 23:30 hrs, 02 nights, Rs.1,800 (own cost).";
        assertThat(Translations.numbersPreserved(source, "হাওড়া থেকে ১২৩০৭ ট্রেনে ২৩:৩০-এ যাত্রা, ২ রাত, ১৮০০ টাকা (নিজ খরচে)।")).isTrue();
        assertThat(Translations.numbersPreserved(source, "হাওড়া থেকে ১২৩০৭ ট্রেনে ১১:৩০-এ যাত্রা, ২ রাত, ১৮০০ টাকা।")).as("time changed").isFalse();
        assertThat(Translations.numbersPreserved(source, "হাওড়া থেকে ১২৩০৭ ট্রেনে ২৩:৩০-এ যাত্রা, দুই রাত।")).as("numbers dropped").isFalse();
        assertThat(Translations.numbersPreserved("dep. at 17. 4 0 Hrs.", "ট্রেন ছাড়বে ১৭:৪০-এ।")).as("stray spaces in the source").isTrue();
        assertThat(Translations.numbersPreserved("Day 5 and 5", "দিন ৫")).as("both occurrences").isFalse();
    }

    @Test
    void aDigitTypedInsideAWordIsNotANumber() {
        assertThat(Translations.numbersPreserved("picni9c lunch at 2 pm", "পিকনিক লাঞ্চ")).as("real number dropped").isFalse();
        assertThat(Translations.numbersPreserved("picni9c lunch at 2 pm", "২টোয় পিকনিক লাঞ্চ")).isTrue();
        assertThat(Translations.numbersPreserved("Day 9 lunch", "দুপুরের খাবার")).isFalse();
    }
}
