# Test-only JSON-Java

`json-20250517.jar` is the unchanged official Maven Central artifact
`org.json:json:20250517`. It is used only to compile and run host-side tests of
production JSON/configuration code. It is not an Android runtime dependency.

- Official source: https://github.com/stleary/JSON-java/tree/20250517
- Official artifact: https://repo.maven.apache.org/maven2/org/json/json/20250517/json-20250517.jar
- SHA-256: `3ea61b2a06e31edf1c91134fe9106b0ebb16628be169f3db75bc7a2b06b45796`
- Original license is preserved in `JSON-Java-LICENSE`.

The fixed artifact is vendored because the first native CI gate received HTTP
429 from Maven Central before any native tests ran. Tests verify the checksum
and do not depend on a fresh Maven request.
