# Corpus benchmark, MutKt 0.6.1

MutKt run on popular open-source Kotlin JVM and Android projects, with each project's own tests and no change to them.

## Method

- Repos: public Kotlin projects on GitHub, chosen for popularity and for a Gradle module with its own JUnit tests.
- Run: MutKt ran on one module of the repo. A run that produced a mutation report is in the results table; one that stopped before a report is listed with its cause, and a repo that was not run under skipped.
- Harness: tools/e2e/run.sh with a corpus file (see Reproduction); MutKt built from this repository's master (see Setup), one module and one or more packages per repo (targetClasses).
- Score: (Killed + Timeout) / (mutants - Error); NoCoverage counts against it.
- Minutes: wall time of the run, dependency download and build included, as noted in the run log (not published).

## Setup

- MutKt: a 0.6.1 development build, built from this repository's master and published to a local Maven repository by `tools/e2e/run.sh`. Fixes merged while the corpus ran: a repo that exposed a MutKt problem was re-run on the master that fixed it, and the rest keep the report of the build they first ran on.
- Machine: Apple M3 Pro (Mac15,6), 11 cores, 18 GB memory, macOS 26.
- JDKs: Gradle ran on JDK 21 for 106 of the 111 repos with a report and on JDK 17 for 5 (the `jdk` field of each corpus entry); a few builds also needed a toolchain such as 25 or 27, provisioned by Gradle or passed with `gradleArgs`.
- Settings: `threads` and `operators` at their defaults for every repo; `timeoutMs` at its default for 84 repos and 120000 for 27, as set in each corpus entry; `targetClasses` one or more package patterns of the module per repo (see the module column), so a repo is a slice of its code, not all of it.
- Test engines per corpus entry: JUnit Jupiter 36 repos, vintage (JUnit 4) 76, Robolectric 30, Kotest 9 (a repo can use several).
- Harness: `tools/e2e/run.sh` runs `<module>:mutkt` with `--no-scan --dependency-verification lenient`. MutKt is applied by an init script (98 repos) or by a small build patch when the build refuses that (13 repos, for example a toolchain the machine lacks); the tests are never changed.

## Summary

Repos with a mutation report: 111

Ran but stopped before a report: 14 (causes in the table)

Skipped: 12

Types with a report: jvm-lib 47, android-lib 42, android-app 13, gradle-plugin 7, jvm-app 2

## Results

| Repo | Type | Module | Mutants | Killed | Survived | No coverage | Timeout | Error | Score | Minutes | Status |
|---|---|---|---|---|---|---|---|---|---|---|---|
| [adyen](https://github.com/adyen/adyen-android) | android-lib | :core | 83 | 48 | 1 | 34 | 0 | 0 | 57.8% | 1.4 | PASS |
| [aedile](https://github.com/sksamuel/aedile) | jvm-lib | :aedile-core | 47 | 28 | 2 | 17 | 0 | 0 | 59.6% | 1.0 | PASS |
| [aegis](https://github.com/beemdevelopment/Aegis) | android-app | :app | 252 | 129 | 19 | 94 | 10 | 0 | 55.2% | 5.7 | PASS |
| [amplitude](https://github.com/amplitude/Amplitude-Kotlin) | jvm-lib | :analytics-core | 375 | 295 | 47 | 30 | 3 | 0 | 79.5% | 5.8 | PASS |
| [android-fhir](https://github.com/google/android-fhir) | android-lib | :workflow | 185 | 83 | 10 | 92 | 0 | 0 | 44.9% | 4.1 | PASS |
| [android-maps-utils](https://github.com/googlemaps/android-maps-utils) | android-lib | :clustering | 561 | 325 | 152 | 73 | 11 | 0 | 59.9% | 10.2 | PASS |
| [android-showcase](https://github.com/igorwojda/android-showcase) | android-lib | :feature:album | 147 | 67 | 1 | 79 | 0 | 0 | 45.6% | 1.8 | PASS |
| [aniyomi](https://github.com/aniyomiorg/aniyomi) | android-lib | :domain | 827 | 120 | 38 | 669 | 0 | 0 | 14.5% | 1.0 | PASS |
| [ankidroid](https://github.com/ankidroid/Anki-Android) | jvm-lib | :libanki | 235 | 64 | 21 | 150 | 0 | 0 | 27.2% | 0.6 | PASS |
| [antennapod](https://github.com/AntennaPod/AntennaPod) | android-lib | :parser:feed | 298 | 154 | 43 | 101 | 0 | 0 | 51.7% | 5.2 | PASS |
| [anvil](https://github.com/square/anvil) | jvm-lib | :compiler | 160 | 97 | 6 | 50 | 7 | 0 | 65.0% | 63.8 | PASS |
| [auth0](https://github.com/auth0/Auth0.Android) | android-lib | :auth0 | 103 | 86 | 6 | 3 | 8 | 0 | 91.3% | 51.0 | PASS |
| [autodispose](https://github.com/uber/AutoDispose) | jvm-lib | :autodispose | 206 | 112 | 34 | 59 | 1 | 0 | 54.9% | 4.5 | PASS |
| [avro4k](https://github.com/avro-kotlin/avro4k) | jvm-lib | :core | 111 | 96 | 10 | 4 | 1 | 0 | 87.4% | 7.5 | PASS |
| [bitwarden](https://github.com/bitwarden/android) | android-lib | :network | 78 | 58 | 1 | 9 | 0 | 10 | 85.3% | 1.4 | PASS |
| [braintree](https://github.com/braintree/braintree_android) | android-lib | :BraintreeCore | 377 | 300 | 42 | 35 | 0 | 0 | 79.6% | 8.9 | PASS |
| [cash-app-pay](https://github.com/cashapp/cash-app-pay-android-sdk) | android-lib | :core | 255 | 105 | 45 | 103 | 2 | 0 | 42.0% | 8.0 | PASS |
| [checkout-sheet-kit](https://github.com/Shopify/checkout-sheet-kit-android) | android-lib | :lib | 514 | 288 | 20 | 206 | 0 | 0 | 56.0% | 12.0 | PASS |
| [cohort](https://github.com/sksamuel/cohort) | jvm-lib | :cohort-api | 234 | 24 | 22 | 186 | 2 | 0 | 11.1% | 0.9 | PASS |
| [commons-app](https://github.com/commons-app/apps-android-commons) | android-app | :app | 158 | 69 | 52 | 37 | 0 | 0 | 43.7% | 10.0 | PASS |
| [cryptomator](https://github.com/cryptomator/android) | android-lib | :domain | 784 | 337 | 27 | 418 | 2 | 0 | 43.2% | 4.0 | PASS |
| [dagp](https://github.com/autonomousapps/dependency-analysis-gradle-plugin) | gradle-plugin | : | 84 | 27 | 5 | 52 | 0 | 0 | 32.1% | 6.2 | PASS |
| [dataframe](https://github.com/Kotlin/dataframe) | jvm-lib | :core | 339 | 279 | 9 | 36 | 15 | 0 | 86.7% | 6.1 | PASS |
| [davx5](https://github.com/bitfireAT/davx5-ose) | android-lib | :synctools | 94 | 80 | 9 | 5 | 0 | 0 | 85.1% | 2.6 | PASS |
| [dd-sdk-android](https://github.com/DataDog/dd-sdk-android) | android-lib | :features:dd-sdk-android-trace | 51 | 44 | 4 | 3 | 0 | 0 | 86.3% | 3.9 | PASS |
| [deeplinkdispatch](https://github.com/airbnb/DeepLinkDispatch) | jvm-lib | :deeplinkdispatch-base | 877 | 413 | 115 | 340 | 9 | 0 | 48.1% | 1.0 | PASS |
| [detekt](https://github.com/detekt/detekt) | jvm-lib | :detekt-rules-complexity | 251 | 194 | 27 | 19 | 11 | 0 | 81.7% | 5.5 | PASS |
| [dgs-codegen](https://github.com/Netflix/dgs-codegen) | jvm-lib | :graphql-dgs-codegen-shared-core | 99 | 87 | 2 | 10 | 0 | 0 | 87.9% | 10.1 | PASS |
| [dgs-framework](https://github.com/Netflix/dgs-framework) | jvm-lib | :graphql-dgs | 57 | 48 | 5 | 3 | 0 | 1 | 85.7% | 3.6 | PASS |
| [diktat](https://github.com/saveourtool/diktat) | jvm-lib | :diktat-rules | 195 | 156 | 12 | 26 | 1 | 0 | 80.5% | 4.9 | PASS |
| [dokka](https://github.com/Kotlin/dokka) | jvm-lib | :dokka-subprojects:plugin-gfm | 68 | 44 | 3 | 21 | 0 | 0 | 64.7% | 3.4 | PASS |
| [duckduckgo](https://github.com/duckduckgo/Android) | android-lib | :common-utils | 423 | 101 | 10 | 312 | 0 | 0 | 23.9% | 3.3 | PASS |
| [element-x](https://github.com/element-hq/element-x-android) | jvm-lib | :libraries:core | 152 | 43 | 0 | 109 | 0 | 0 | 28.3% | 3.2 | PASS |
| [embrace](https://github.com/embrace-io/embrace-android-sdk) | jvm-lib | :embrace-android-config | 115 | 101 | 6 | 8 | 0 | 0 | 87.8% | 1.4 | PASS |
| [exposed](https://github.com/JetBrains/Exposed) | jvm-lib | :exposed-crypt | 61 | 56 | 3 | 2 | 0 | 0 | 91.8% | 13.5 | PASS |
| [feeder](https://github.com/spacecowboy/Feeder) | android-app | :app | 504 | 321 | 141 | 0 | 42 | 0 | 72.0% | 31.2 | PASS |
| [firebase](https://github.com/firebase/firebase-android-sdk) | android-lib | :firebase-sessions | 71 | 59 | 6 | 6 | 0 | 0 | 83.1% | 3.5 | PASS |
| [florisboard](https://github.com/florisboard/florisboard) | jvm-lib | :lib:kotlin | 77 | 33 | 5 | 36 | 3 | 0 | 46.8% | 1.7 | PASS |
| [gradle-play-publisher](https://github.com/Triple-T/gradle-play-publisher) | gradle-plugin | :play:android-publisher | 102 | 67 | 4 | 31 | 0 | 0 | 65.7% | 1.0 | PASS |
| [graphql-kotlin](https://github.com/ExpediaGroup/graphql-kotlin) | jvm-lib | :graphql-kotlin-schema-generator | 116 | 111 | 0 | 0 | 5 | 0 | 100.0% | 7.5 | PASS |
| [grpc-kotlin](https://github.com/grpc/grpc-kotlin) | jvm-lib | :stub | 60 | 47 | 0 | 13 | 0 | 0 | 78.3% | 2.0 | PASS |
| [home-assistant](https://github.com/home-assistant/android) | android-lib | :common | 310 | 152 | 23 | 122 | 13 | 0 | 53.2% | 8.3 | PASS |
| [hoplite](https://github.com/sksamuel/hoplite) | jvm-lib | :hoplite-core | 98 | 76 | 9 | 13 | 0 | 0 | 77.6% | 13.8 | PASS |
| [horologist](https://github.com/google/horologist) | android-lib | :media:audio-ui | 94 | 30 | 19 | 45 | 0 | 0 | 31.9% | 3.3 | PASS |
| [hotwire-native-android](https://github.com/hotwired/hotwire-native-android) | android-lib | :core | 101 | 80 | 16 | 5 | 0 | 0 | 79.2% | 3.0 | PASS |
| [ical4android](https://github.com/bitfireAT/ical4android) | android-lib | :ical4android | 983 | 61 | 19 | 903 | 0 | 0 | 6.2% | 1.0 | PASS |
| [ivy-wallet](https://github.com/Ivy-Apps/ivy-wallet) | android-lib | :shared:data:core | 92 | 34 | 6 | 31 | 21 | 0 | 59.8% | 7.9 | PASS |
| [jerboa](https://github.com/LemmyNet/jerboa) | android-app | :app | 287 | 74 | 13 | 200 | 0 | 0 | 25.8% | 3.9 | PASS |
| [keepassdx](https://github.com/Kunzisoft/KeePassDX) | android-lib | :database | 571 | 237 | 17 | 313 | 4 | 0 | 42.2% | 4.5 | PASS |
| [kiwix](https://github.com/kiwix/kiwix-android) | android-lib | :core | 75 | 55 | 13 | 7 | 0 | 0 | 73.3% | 9.0 | PASS |
| [komapper](https://github.com/komapper/komapper) | jvm-lib | :komapper-core | 651 | 474 | 50 | 127 | 0 | 0 | 72.8% | 4.7 | PASS |
| [kompendium](https://github.com/bkbnio/kompendium) | jvm-lib | :kompendium-core | 141 | 90 | 43 | 8 | 0 | 0 | 63.8% | 2.0 | PASS |
| [kotlin-jdsl](https://github.com/line/kotlin-jdsl) | jvm-lib | :jpql-render | 36 | 29 | 1 | 6 | 0 | 0 | 80.6% | 2.6 | PASS |
| [kotlin-process](https://github.com/pgreze/kotlin-process) | jvm-lib | : | 41 | 31 | 7 | 0 | 3 | 0 | 82.9% | 3.0 | PASS |
| [kotlinter](https://github.com/jeremymailen/kotlinter-gradle) | gradle-plugin | : | 31 | 20 | 1 | 9 | 1 | 0 | 67.7% | 6.7 | PASS |
| [ksp](https://github.com/google/ksp) | jvm-lib | :common-util | 149 | 26 | 6 | 117 | 0 | 0 | 17.4% | 1.8 | PASS |
| [ktfmt](https://github.com/facebook/ktfmt) | jvm-lib | :ktfmt | 1250 | 952 | 138 | 100 | 60 | 0 | 81.0% | 12.0 | PASS |
| [ktlint](https://github.com/pinterest/ktlint) | jvm-lib | :ktlint-rule-engine-core | 268 | 169 | 23 | 76 | 0 | 0 | 63.1% | 16.4 | PASS |
| [ktor-chat](https://github.com/ktorio/ktor-chat) | jvm-app | :server:rest | 51 | 12 | 2 | 37 | 0 | 0 | 23.5% | 0.5 | PASS |
| [ktor-openapi](https://github.com/smiley4/ktor-openapi-tools) | jvm-lib | :ktor-openapi | 168 | 79 | 59 | 30 | 0 | 0 | 47.0% | 19.8 | PASS |
| [kvaesitso](https://github.com/MM2-0/kvaesitso) | android-lib | :core:base | 121 | 85 | 27 | 9 | 0 | 0 | 70.2% | 1.8 | PASS |
| [leakcanary](https://github.com/square/leakcanary) | jvm-lib | :shark:shark-graph | 1903 | 1117 | 321 | 355 | 73 | 37 | 63.8% | 8.7 | PASS |
| [licensee](https://github.com/cashapp/licensee) | gradle-plugin | : | 29 | 0 | 0 | 29 | 0 | 0 | 0.0% | 7.4 | PASS |
| [lottie](https://github.com/airbnb/lottie-android) | android-lib | :lottie | 1331 | 215 | 143 | 964 | 9 | 0 | 16.8% | 8.2 | PASS |
| [mihon](https://github.com/mihonapp/mihon) | android-lib | :domain | 520 | 298 | 97 | 114 | 11 | 0 | 59.4% | 4.3 | PASS |
| [moshi](https://github.com/square/moshi) | jvm-lib | :moshi | 660 | 487 | 65 | 100 | 8 | 0 | 75.0% | 1.6 | PASS |
| [moshix](https://github.com/ZacSweers/moshix) | jvm-lib | :moshi-adapters | 27 | 25 | 0 | 2 | 0 | 0 | 92.6% | 1.0 | PASS |
| [mpandroidchart](https://github.com/PhilJay/MPAndroidChart) | android-lib | :MPChartLib | 236 | 95 | 26 | 115 | 0 | 0 | 40.3% | 1.3 | PASS |
| [newpipe](https://github.com/TeamNewPipe/NewPipe) | android-app | :app | 443 | 106 | 15 | 322 | 0 | 0 | 23.9% | 4.6 | PASS |
| [nextcloud](https://github.com/nextcloud/android) | android-app | :app | 108 | 67 | 13 | 28 | 0 | 0 | 62.0% | 12.4 | PASS |
| [nextcloud-news](https://github.com/nextcloud/news-android) | android-app | :News-Android-App | 368 | 56 | 25 | 282 | 5 | 0 | 16.6% | 0.4 | PASS |
| [nextcloud-talk](https://github.com/nextcloud/talk-android) | android-app | :app | 75 | 64 | 0 | 11 | 0 | 0 | 85.3% | 2.2 | PASS |
| [okhttp](https://github.com/square/okhttp) | jvm-lib | :logging-interceptor | 52 | 43 | 9 | 0 | 0 | 0 | 82.7% | 0.9 | PASS |
| [okta-idx](https://github.com/okta/okta-mobile-kotlin) | android-lib | :okta-idx-kotlin | 349 | 200 | 55 | 64 | 30 | 0 | 65.9% | 22.4 | PASS |
| [onebusaway](https://github.com/OneBusAway/onebusaway-android) | android-app | :onebusaway-android | 600 | 240 | 39 | 321 | 0 | 0 | 40.0% | 2.6 | PASS |
| [otel-android](https://github.com/open-telemetry/opentelemetry-android) | android-lib | :core | 47 | 42 | 5 | 0 | 0 | 0 | 89.4% | 4.5 | PASS |
| [owncloud](https://github.com/owncloud/android) | android-lib | :owncloudDomain | 99 | 26 | 11 | 62 | 0 | 0 | 26.3% | 2.3 | PASS |
| [pachli](https://github.com/pachli/pachli-android) | android-lib | :core:network | 144 | 100 | 15 | 29 | 0 | 0 | 69.4% | 3.3 | PASS |
| [paraphrase](https://github.com/cashapp/Paraphrase) | gradle-plugin | :plugin | 201 | 133 | 38 | 30 | 0 | 0 | 66.2% | 1.0 | PASS |
| [pocket-casts](https://github.com/Automattic/pocket-casts-android) | android-lib | :modules:services:utils | 616 | 224 | 8 | 381 | 3 | 0 | 36.9% | 3.8 | PASS |
| [pokedex](https://github.com/skydoves/Pokedex) | android-lib | :core-data | 1 | 1 | 0 | 0 | 0 | 0 | 100.0% | 1.1 | PASS |
| [posthog](https://github.com/PostHog/posthog-android) | jvm-lib | :posthog | 225 | 108 | 38 | 79 | 0 | 0 | 48.0% | 12.8 | PASS |
| [quran-android](https://github.com/quran/quran_android) | android-app | :app | 227 | 131 | 21 | 75 | 0 | 0 | 57.7% | 6.1 | PASS |
| [radiography](https://github.com/square/radiography) | android-lib | :radiography | 248 | 68 | 17 | 162 | 1 | 0 | 27.8% | 2.2 | PASS |
| [readium](https://github.com/readium/kotlin-toolkit) | android-lib | :readium:readium-shared | 430 | 310 | 10 | 110 | 0 | 0 | 72.1% | 8.0 | PASS |
| [readyou](https://github.com/ReadYouApp/ReadYou) | android-app | :app | 291 | 25 | 5 | 261 | 0 | 0 | 8.6% | 3.0 | PASS |
| [retrofit](https://github.com/square/retrofit) | jvm-lib | :retrofit-adapters:rxjava3 | 58 | 56 | 1 | 1 | 0 | 0 | 96.6% | 1.0 | PASS |
| [revenuecat](https://github.com/RevenueCat/purchases-android) | android-lib | :purchases | 332 | 262 | 40 | 30 | 0 | 0 | 78.9% | 35.0 | PASS |
| [ribs](https://github.com/uber/RIBs) | jvm-lib | :libraries:rib-base | 109 | 55 | 13 | 40 | 1 | 0 | 51.4% | 13.3 | PASS |
| [sandwich](https://github.com/skydoves/sandwich) | jvm-lib | :sandwich-retrofit | 37 | 21 | 2 | 14 | 0 | 0 | 56.8% | 1.0 | PASS |
| [scrimage](https://github.com/sksamuel/scrimage) | jvm-lib | :scrimage-filters | 300 | 169 | 92 | 31 | 8 | 0 | 59.0% | 3.3 | PASS |
| [sdmaid-se](https://github.com/d4rken-org/sdmaid-se) | android-lib | :app-common-data | 44 | 7 | 0 | 37 | 0 | 0 | 15.9% | 5.0 | PASS |
| [segment](https://github.com/segmentio/analytics-kotlin) | jvm-lib | :core | 527 | 339 | 44 | 144 | 0 | 0 | 64.3% | 18.0 | PASS |
| [sentry-java](https://github.com/getsentry/sentry-java) | jvm-lib | :sentry | 1120 | 817 | 91 | 201 | 9 | 2 | 73.9% | 18.2 | PASS |
| [shadow](https://github.com/GradleUp/shadow) | gradle-plugin | : | 446 | 260 | 42 | 144 | 0 | 0 | 58.3% | 5.7 | PASS |
| [signal](https://github.com/signalapp/Signal-Android) | jvm-lib | :core:util-jvm | 164 | 98 | 25 | 18 | 23 | 0 | 73.8% | 5.2 | PASS |
| [simplenote-android](https://github.com/Automattic/simplenote-android) | android-app | :Simplenote | 91 | 59 | 8 | 24 | 0 | 0 | 64.8% | 2.0 | PASS |
| [skrapeit](https://github.com/skrapeit/skrape.it) | jvm-lib | :html-parser | 289 | 221 | 59 | 9 | 0 | 0 | 76.5% | 1.9 | PASS |
| [sol](https://github.com/kylecorry31/sol) | jvm-lib | : | 217 | 161 | 29 | 27 | 0 | 0 | 74.2% | 2.0 | PASS |
| [spotbugs-gradle-plugin](https://github.com/spotbugs/spotbugs-gradle-plugin) | gradle-plugin | : | 165 | 84 | 9 | 72 | 0 | 0 | 50.9% | 1.3 | PASS |
| [spotless](https://github.com/diffplug/spotless) | jvm-lib | :lib | 117 | 56 | 6 | 55 | 0 | 0 | 47.9% | 2.0 | PASS |
| [sqldelight](https://github.com/cashapp/sqldelight) | jvm-lib | :sqldelight-compiler | 371 | 330 | 27 | 14 | 0 | 0 | 88.9% | 4.8 | PASS |
| [stream-chat](https://github.com/getstream/stream-chat-android) | jvm-lib | :stream-chat-android-core | 72 | 49 | 2 | 21 | 0 | 0 | 68.1% | 2.2 | PASS |
| [stripe](https://github.com/stripe/stripe-android) | android-lib | :stripe-core | 255 | 181 | 32 | 41 | 1 | 0 | 71.4% | 6.2 | PASS |
| [tasks](https://github.com/tasks/tasks) | android-app | :app | 459 | 106 | 49 | 275 | 29 | 0 | 29.4% | 5.4 | PASS |
| [thunderbird](https://github.com/thunderbird/thunderbird-android) | android-lib | :legacy:core | 400 | 329 | 46 | 24 | 1 | 0 | 82.5% | 10.6 | PASS |
| [voice](https://github.com/PaulWoitaschek/Voice) | android-lib | :core:scanner | 413 | 298 | 48 | 60 | 7 | 0 | 73.8% | 15.1 | PASS |
| [wikipedia](https://github.com/wikimedia/apps-android-wikipedia) | android-lib | :analytics:testkitchen | 385 | 175 | 17 | 193 | 0 | 0 | 45.5% | 0.5 | PASS |
| [wire](https://github.com/square/wire) | jvm-app | :wire-compiler | 191 | 93 | 16 | 82 | 0 | 0 | 48.7% | 2.2 | PASS |
| [wordpress-fluxc](https://github.com/wordpress-mobile/WordPress-Android) | android-lib | :libs:fluxc | 213 | 127 | 10 | 76 | 0 | 0 | 59.6% | 7.7 | PASS |
| [workflow-kotlin](https://github.com/square/workflow-kotlin) | jvm-lib | :workflow-testing | 293 | 196 | 31 | 57 | 9 | 0 | 70.0% | 4.2 | PASS |

### Ran but stopped before a report

| Repo | Type | Cause |
|---|---|---|
| mavericks | jvm-lib | the project's own `:mvrx-common:test` fails the same four tests, so the baseline is red (reported correctly). |
| paparazzi | jvm-lib | baseline red, classes injected by a ByteBuddy agent cannot see the layoutlib `android.*` classes in the isolated loader (see Limits). |
| amaze | android-app | the build fails before MutKt starts, the Rust Android plugin needs the Android NDK. |
| kickstarter | android-app | the open-source build needs private native secrets, so the app does not compile. |
| protonvpn | android-app | its own unit tests fail on the macOS host (a Rust library loaded through JNA), and the open-source flavor's tests do not compile. |
| sonar-kotlin | jvm-lib | the build needs credentials for a private artifact repository. |
| kotlin-language-server | jvm-app | its own `:server:test` fails too (a Kotlin compiler version mismatch in the Gradle cache). |
| compose-lints | jvm-lib | the baseline passes (328 s) but the mutation phase did not finish in 60 minutes; stopped by hand. |
| github-workflows-kt | jvm-lib | its own `RunnerTypeTest` checks live GitHub runner labels and fails too. |
| dependency-graph-generator | gradle-plugin | its own TestKit test fails, Graphviz `dot` is not installed. |
| compose-rules | jvm-lib | the baseline passes (89 s) but the mutation phase did not finish in about 105 minutes; stopped by the runner's wall clock. |
| breezy-weather | android-lib | its own tests fail under `testDebugUnitTest` (`android.icu` methods not mocked). |
| openhab | android-app | baseline red, a test scans the classpath through Guava `ClassPath` on the system class loader, which does not see the isolated loader (MUTKT-277, see Limits). |
| trail-sense | android-app | its own `DailyTemperatureCalculatorTest` fails under `testDebugUnitTest` too. |

### Skipped

| Repo | Type | Reason |
|---|---|---|
| gradle-doctor | gradle-plugin | plugin lives in an included build (includeBuild("doctor-plugin"), no own wrapper) and pins a Java 11 test launcher; tests mostly TestKit; not run |
| ktlint-gradle | gradle-plugin | plugin is an included build (pluginManagement includeBuild("./plugin")) and its src/test suite is TestKit functional tests; not run |
| mockito-kotlin | jvm-lib | tests live in included builds (tests/, no-coroutine-tests/); the published module has 2 test files |
| socialite | android-app | 1 unit test file; rest is instrumented |
| kotlinx-benchmark | gradle-plugin | plugin is an included build; runtime is KMP; integration tests are TestKit |
| gradle-profiler | jvm-app | tests are Groovy/Spock (78 .groovy files) |
| unciv | jvm-app | tests live in a separate :tests project (custom srcDir) exercising :core; MutKt mutates only the module with the tests |
| kotatsu | android-app | 3 unit test files |
| droidkaigi-2025 | android-app | KMP (kmp convention plugins; no src/test unit tests) |
| firefox-android | android-app | repo archived; moved into the Firefox monorepo (mach build, not Gradle-root) |
| misk | jvm-lib | no gradlew (Hermit-managed Gradle in bin/); run.sh needs a wrapper |
| komikku | android-app | Mihon fork (mihon already covered); 8 :domain + 11 :app unit test files |

## Aggregates

- Repos with a report: 111; mutants: 31602; Killed 16692, Survived 3172, NoCoverage 11225, Timeout 463, RuntimeError 50
- Score over all mutants: 54.4%
- Per-repo score: median 63.8%, mean 59.4%
- Wall time per repo (minutes, build included): median 4.1, mean 6.8
- NO_COVERAGE share of all mutants: 35.5%

Survivors by operator:

| Operator | Mutants | Survived | Survival rate | Share of survivors |
|---|---|---|---|---|
| negate-conditionals | 13146 | 880 | 6.7% | 27.7% |
| conditionals-boundary | 2100 | 767 | 36.5% | 24.2% |
| null-returns | 5090 | 423 | 8.3% | 13.3% |
| arithmetic | 3279 | 412 | 12.6% | 13.0% |
| true-returns | 1826 | 237 | 13.0% | 7.5% |
| false-returns | 1766 | 174 | 9.9% | 5.5% |
| empty-returns | 2735 | 153 | 5.6% | 4.8% |
| return-vals | 1660 | 126 | 7.6% | 4.0% |

### Generated-code noise

0.6.1 is meant not to mutate code the compilers generate, so that a survivor points at code someone wrote; the leftover counts below show how far that holds in these reports. The filters and skip rules are listed in [operators.md](operators.md#noise-filters): assertion guards, Compose compiler code, the suspend state machine, inlined function bodies and `finally` copies, `when` on strings and enums, SAM wrappers and callable references, `@JvmOverloads` forwarders, interface `DefaultImpls`, enum `values`/`valueOf`, data class members, delegation forwarders, and the code of kotlinx.serialization and kotlin-parcelize. User-written code in those classes is still mutated.

What the reports show, with the limit that they were produced while the filters were being merged (a repo was re-run only when its own issue required it), so the leftovers below are an upper bound for the final build:

- NO_COVERAGE is 35.5% of all 31,602 mutants: code that no test of the module reaches, not generated code.
- 28 mutants (0.09%) sit on line 1 of their file, the signature of line-less generated code.
- 109 mutants in `$$serializer` classes (4 repos), 20 in `$$inlined` classes (6 repos), 20 in interface `DefaultImpls` (9 repos) and 3 in a `$Creator` (1 repo) come from reports taken before those rules merged.

No 0.6.0 run was made on the same repos, so there is no before and after share.

## What the run found

Issues the run found in MutKt, one line each with its MUTKT-n. All are fixed on master for 0.6.1 unless the line says otherwise.

### False results

- MUTKT-234: mutants on trivial paths timed out under machine load (timeouts are now confirmed by a rerun).
- MUTKT-279: a mutant whose tests run longer than `timeoutMs` always timed out and counted as detected.
- MUTKT-244: one test failing in the coverage baseline dropped per-test coverage for the whole run.
- MUTKT-238: a lambda of a lazy delegate that never ran was SURVIVED instead of NO_COVERAGE.
- MUTKT-285: two test classes missing from `testFiles` made 12 reachable mutants NO_COVERAGE.
- MUTKT-259: kills credited to a Kotest `SpecInstantiationException` were not verified.
- MUTKT-268: 86 "flaky test" ERRORs on one repo (segment) were not flakiness: with kill confirmation run apart from the other test JVMs (MUTKT-275) the default-threads re-run has none.
- MUTKT-275: kill confirmation ran while other test JVMs were active, so interference was reported as flakiness.
- MUTKT-288: an `empty-returns` mutant on a value-class empty array returned what the code already returned.

### Noise

- MUTKT-223: assertion guards (`assert`, `$assertionsDisabled`, `_Assertions.ENABLED`) are skipped.
- MUTKT-252: kotlinc SAM-conversion wrappers that only forward to a lambda are skipped.
- MUTKT-255: generated callable-reference classes (`x::f`, `this::p`) are skipped.
- MUTKT-256: anonymous-object templates of inline functions are skipped.
- MUTKT-281: `@JvmOverloads` overloads without line numbers had mutants on line 1.
- MUTKT-286: `@JvmOverloads` forwarders with parameter null checks were still mutated.
- MUTKT-290: regenerated `$$inlined$` classes were listed as files under a library source name.
- MUTKT-291: a library inline function inside a lambda of a user call leaked a loop-header mutant.
- MUTKT-292: an interface `DefaultImpls` forwarder in an object expression was mutated twice.
- MUTKT-221: survivors on getters that return a constructor default; documented in the FAQ, no filter (see Limits).

### Build failures

- MUTKT-245 and MUTKT-257: the test task's filter and include/exclude patterns were ignored.
- MUTKT-266: the test task's environment variables were not forwarded to the test JVMs.
- MUTKT-267: `java.class.path` was not set in test JVMs, so tests that spawn a JVM missed the project classpath.
- MUTKT-253: JDBC drivers on the test classpath were not found by `DriverManager`.
- MUTKT-247: native code writing to the child's stdout desynchronised the fork protocol.
- MUTKT-258: a test that nulls the context class loader broke the launcher for the tests after it.
- MUTKT-270: a launcher session listener that throws `NoClassDefFoundError` killed the baseline fork.
- MUTKT-271: classes injected by an agent could not see layoutlib classes; merged, but paparazzi was not re-run to a report (see Limits).
- MUTKT-272 and MUTKT-273: baseline failures only under MutKt (a scheduler test, duplicate of MUTKT-266; an `assertSame` on a boxed thread id in MutKt workers).
- MUTKT-276: task registration read the task dependencies of another project, which breaks isolated projects.
- MUTKT-282: Compose-only classes made mutants fail with `NoClassDefFoundError`.
- MUTKT-283: test JVMs used the JVM default heap, Gradle test workers default to 512 MB.
- MUTKT-284: the baseline deadline was 5 x `timeoutMs`, so a default-timeout project with a baseline over 5 minutes failed.
- MUTKT-287: resource URLs of project class files used a private scheme that `java.nio` paths cannot resolve.
- MUTKT-277: Guava `ClassPath.from(system loader)` sees no project classes; the issue is closed, the repo (openhab) still stops (see Limits).
- MUTKT-249: harness, corpus entry changes were not configuration-cache inputs.
- MUTKT-261 and MUTKT-269: CI downloads hit Maven Central 429s and a PR-saved Gradle cache could lack jars.

### Report usefulness

- MUTKT-106: a new `data-class-copy` mutant that returns the original object.
- MUTKT-224: classes without mutant sites were missing from the report.
- MUTKT-237: mutants only out-of-process tests reach (TestKit, spawned JVMs) now say so.
- MUTKT-250: `killedBy` named the first failing test in run order, often an unrelated one.
- MUTKT-280: `killedBy` labels were cut at 200 characters mid-bracket.
- MUTKT-254: ERROR "Forked test JVM failed (exit code 3)" carried no cause.
- MUTKT-289: the NO_COVERAGE reason said no test reached lines that tests do reach.
- MUTKT-248: a baseline that discovers no tests now fails or warns (it reported 100% NO_COVERAGE with a green build).
- MUTKT-278: an `engines` entry that is not on the test classpath is now named.
- MUTKT-260: a module without test classes was analysed and every mutant was NO_COVERAGE; it is now skipped (`No test classes, nothing to analyse`) and writes no report.
- MUTKT-263: the test JVM's Robolectric settings are logged with `--info`.

### Still open

- MUTKT-229: skipping branches whose only effect is logging (Timber, `android.util.Log`, SLF4J) is in the backlog; `@SuppressMutations` is the workaround.
- MUTKT-264: the documentation review for 0.6.1 is not done.

Investigated, not changed: MUTKT-222 and MUTKT-230 were canceled.

## Examples of test gaps

Survivors in public code, each with the test that would kill it. They come from the reports of this run, read against the project's tests; none of these is a MutKt defect.

- okhttp, `HttpLoggingInterceptor.kt` lines 334-343 (query redaction): five survivors (`negate-conditionals` at 334 twice, 341 and 343, `empty-returns` at 337). The two redaction tests compute the expected URL with the `redactUrl` they test, so any change to it passes. A test that asserts the logged line against a literal URL with the sensitive query value replaced kills them.
- leakcanary, `LongDeque.kt` line 20 (`isEmpty`): `true-returns` survives. The "new deque is empty" test asserts only the true case. A test that pushes a value and asserts `isEmpty()` is false kills it.
- aniyomi, `Chapter.kt` line 20 (`chapterNumber >= 0f`): `conditionals-boundary` and `true-returns` survive. No test checks a chapter number of exactly 0 or a negative one. Tests with `0f` (recognised) and `-1f` (not) kill both.
- mihon, `GetApplicationRelease.kt` line 38: `conditionals-boundary` (`>` to `>=`) survives. The nightly build with the same commit count as the installed one is never tested. A test with equal counts that expects no update kills it.
- quran-android, `TranslationManagerPresenter.kt` lines 57-68 (cache staleness): at line 57 the `arithmetic`, `conditionals-boundary` and `negate-conditionals` mutants survive, at line 59 a `negate-conditionals`, and at line 68 only the `conditionals-boundary` one (the other two mutants of line 68 are killed). Only the fresh-cache case is tested. A test with a cache older than the interval, and one exactly at the limit, kills them.
- moshi, `LinkedHashTreeMap.kt` lines 329, 502, 537 and 548: `size` after `removeInternal`, the `size` getters of the entry and key views, and `KeySet.contains` survive. No test removes an entry through the map and then checks `size` or key membership. One test that does kills all four.

## Limits

- Kotlin Multiplatform projects without a JVM-only Gradle module are not supported yet (planned for 0.7.0).
- MutKt mutates the module it runs on, so tests that live in another module do not reach it.
- Tests that run the code in a separate Gradle build (TestKit) do not cover it: its mutants are NO_COVERAGE.
- Tests that install a Java agent (Paparazzi's ByteBuddy) can behave differently in the isolated class loader: paparazzi stops before a report.
- A test that scans the classpath through Guava `ClassPath.from(ClassLoader.getSystemClassLoader())` sees no project classes (openhab).
- Mutant JVMs run side by side on one machine, so tests that write fixed paths under `/tmp` or bind fixed ports can interfere with each other.
- Tests that inspect the live JVM (heap dumps) see state left by earlier tests in a reused test JVM: 37 ERRORs on leakcanary, which kill confirmation marks as flaky.
- Screenshot tests gated by a Roborazzi property (record, compare or verify) exercise the code only when it is set, so the mutants behind them are NO_COVERAGE.
- Getters of constructor defaults (`val excludes = listOf()`) survive, since no test sets a non-default value; use a non-default value in a test or `@SuppressMutations`.
- A suite whose baseline takes minutes can leave the mutation phase running for hours: compose-lints and compose-rules were stopped.
- The score depends on `targetClasses`: every repo here is a slice of one module, so scores compare tests of that slice, not whole projects.

## Reproduction

The corpus file (with the commit of each repo) and the run log are not published; the per-repo numbers are in the results table. `tools/e2e/run.sh --corpus <corpus.json> <name>` runs one repo from a corpus file in the format of `tools/e2e/corpus.json`, and the tables above come from `tools/e2e/benchmark_report.py` (see `tools/e2e/README.md`).
