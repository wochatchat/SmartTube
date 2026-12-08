package com.liskovsoft.smartyoutubetv2.common.translation;

/** Public web-client configuration for Google's experimental translateHtml endpoint. */
final class Google2Config {
    static final String ENDPOINT = "https://translate-pa.googleapis.com/v1/translateHtml";

    // Public shared client credential from the audited Kiss Translator preset.
    // It is not a private project secret and must stay out of logs and diagnostics.
    static final String API_KEY = "AIzaSyATBXajvzQLTDHEQbcpq0Ihe0vWDHmO520";

    private Google2Config() {
    }
}
