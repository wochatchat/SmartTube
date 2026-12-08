# Translation providers

SmartTube's optional translation layer keeps the original text as the fallback value. Requests use a separate OkHttp client, bounded retries, per-provider health state, and a cache keyed by provider, target language, and source text.

The default provider remains Google Translate's web endpoint. Microsoft Edge supports array batches. Volcengine and Google2 HTML are experimental providers exposed for testing and may change or become unavailable without notice.

## Provider behavior

- Google: one request per source item, automatic source-language detection.
- Microsoft Edge: ordered JSON array requests and responses.
- Volcengine: one JSON request per item; the simplified Chinese target is mapped to `zh` and the endpoint keeps its trailing slash.
- Google2 HTML: ordered batch requests using `translateHtml`; line breaks are represented as `<br>` and URLs and video timestamps are protected with HTML placeholders before translation.

Every provider validates its response shape and rejects missing, empty, reordered, or incomplete values. The manager then returns the original value for failed items and records the provider health state. It never retries forever or switches providers automatically.

Google2 uses the public shared web-client configuration published by the audited reference preset. It is experimental client configuration, not a SmartTube private credential; it is kept out of preferences, logs, diagnostics, and this document. The endpoint can be rate limited or withdrawn at any time.

The translation switch is off by default. Provider and target-language changes isolate cache entries and invalidate stale UI callbacks. Disabling translation immediately makes cards, playback titles, descriptions, and comments use their original values.
