# Translation providers

SmartTube's optional translation layer keeps the original text as the fallback value. Requests use a separate OkHttp client, bounded retries, per-provider health and cooldown state, and a cache keyed by provider, target language, and source text. A provider that returns HTTP 429 or a 503 with `Retry-After` is cooled down; cached translations remain available, and cache misses return the source text until one recovery probe is allowed. The TV translation settings show in-memory aggregate request, success, latency, cache-hit, fallback, and cooldown statistics; clearing them does not clear provider cooldowns.

The default provider remains Google Translate's web endpoint. Microsoft Edge supports array batches. Volcengine and Google2 HTML are experimental providers exposed for testing and may change or become unavailable without notice.

## Provider behavior

- Google: one request per source item, automatic source-language detection.
- Microsoft Edge: ordered JSON array requests and responses.
- Volcengine: one JSON request per item; simplified Chinese maps to `zh`, traditional Chinese to `zh-Hant`, and the endpoint keeps its trailing slash. If automatic detection echoes the source despite detecting a different language, one additional request uses that detected source explicitly. The revised provider cache namespace prevents old echo results from being reused.
- Google2 HTML: ordered batch requests using `translateHtml`; line breaks are represented as `<br>` and URLs and video timestamps are protected with HTML placeholders before translation.

Every provider validates its response shape and rejects missing, empty, reordered, or incomplete values. The manager then returns the original value for failed items and records the provider health state. It never retries forever or switches providers automatically.

Google2 uses the public shared web-client configuration published by the audited reference preset. It is experimental client configuration, not a SmartTube private credential; it is kept out of preferences, logs, diagnostics, and this document. The endpoint can be rate limited or withdrawn at any time.

The translation switch is off by default. Provider and target-language changes isolate cache entries and invalidate stale UI callbacks. Disabling translation immediately makes cards, playback titles, descriptions, and comments use their original values.

## TV description and comment behavior

Descriptions open with the original text and request translation only when the viewer presses Translate. The same detail page updates in place and provides Show original / Show translation without another request. It keeps URL and timestamp click handling on both versions; token preservation is provided by Google2 HTML, while other providers can change the underlying text. Leaving the page detaches the view callback, so a late result cannot reopen it. Failed requests keep the original and allow another explicit attempt.

Comment backups retain translated parts when the provider, target language and translation configuration still match. Switching Keep original comments changes presentation without invalidating translations or pending requests. Provider/language changes and disabling translation restore the original text. Callbacks from an older comment view cannot update its replacement.

Long-text requests preserve UTF-16 surrogate pairs and CRLF boundaries within the existing 4500-character limit. Comment display splitting also keeps short emoji translations and CRLF pairs intact when there are more source parts than translated code points. Live chat translation remains outside this feature.
