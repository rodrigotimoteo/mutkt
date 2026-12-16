# Corpus benchmark, MutKt 0.7.0

MutKt run on popular open-source Kotlin JVM and Android projects, with each project's own tests and no change to them.

## Method

- Repos: public Kotlin projects on GitHub, chosen for popularity and for a Gradle module with its own JUnit tests.
- Run: MutKt ran on one module of the repo. A run that produced a mutation report is in the results table; one that stopped before a report is listed with its cause, and a repo that was not run under skipped.
- Harness: tools/e2e/run.sh with a corpus file (see Reproduction); MutKt built from this repository's master (see Setup), one module and one or more packages per repo (targetClasses).
- Score: (Killed + Timeout) / (mutants - Error); NoCoverage counts against it.
- Minutes: wall time of the run, dependency download and build included, as noted in the run log (not published).

## Setup

- MutKt: a 0.7.0 release candidate build, built from this repository's master and published to a local Maven repository by `tools/e2e/run.sh`. A repo that exposed a MutKt problem was re-run on the master that fixed it.
- Machine: Apple M3 Pro (Mac15,6), 11 cores, 18 GB memory, macOS 26.
- Runner: `tools/e2e/queue.sh` ran each repo in turn with an outer limit of 2700 s per repo, build and dependency download included; a run over the limit stops without a report.
- Corpus: 719 entries, 642 of them ran (421 with a report, 221 stopped before one) and 77 did not: the run was stopped because time ran out. The corpus was worked as two halves (alternate names), each from its first and its last name toward the middle, and stopped before they met, so the entries not run are the middle names of each half (`fieldwatch` to `puppygit` in one, `filekit` to `june` in the other), not chosen by result.
- JDKs: Gradle ran on JDK 21 for 405 of the 421 repos with a report and on JDK 17 for 16 (the `jdk` field of each corpus entry).
- Settings: `threads` and `operators` at their defaults for every repo; `timeoutMs` at its default for 386 repos and 120000 for 33, as set in each corpus entry (one repo each at 30000 and 600000); the mutation phase was cut off after 6 minutes per repo, so a repo's mutant count is what fitted in that budget, not every mutant of its slice; `targetClasses` one or more package patterns of the module per repo (see the module column), so a repo is a slice of its code, not all of it.
- Test engines per corpus entry: vintage (JUnit 4) 383 repos, Robolectric 109, JUnit Jupiter 40, Kotest 3 (a repo can use several).
- Harness: `tools/e2e/run.sh` runs `<module>:mutkt` with `--no-scan --dependency-verification lenient`; the tests are never changed.

## Summary

Repos with a mutation report: 421

Ran but stopped before a report: 221 (causes in the table)

Skipped: 0

Types with a report: android-app 198, android-lib 135, jvm-lib 79, jvm 5, android 2, jvm-app 1, gradle-plugin 1

## Results

| Repo | Type | Module | Mutants | Killed | Survived | No coverage | Timeout | Error | Score | Minutes | Status |
|---|---|---|---|---|---|---|---|---|---|---|---|
| [aabrowser](https://github.com/kododake/AABrowser) | android-app | :app | 433 | 5 | 0 | 428 | 0 | 0 | 1.2% | 1.0 | PASS |
| [aare](https://github.com/prototux/AARE) | android-app | :app | 1108 | 350 | 47 | 708 | 3 | 0 | 31.9% | 8.0 | PASS |
| [ad-silence](https://github.com/aghontpi/ad-silence) | android-app | :app | 125 | 2 | 0 | 123 | 0 | 0 | 1.6% | 0.0 | PASS |
| [adam](https://github.com/Malinskiy/adam) | jvm-lib | :adam | 17 | 9 | 3 | 3 | 2 | 0 | 64.7% | 8.0 | PASS |
| [adyen](https://github.com/adyen/adyen-android) | android-lib | :core | 72 | 41 | 1 | 30 | 0 | 0 | 56.9% | 1.0 | PASS |
| [aegis](https://github.com/beemdevelopment/Aegis) | android-app | :app | 252 | 128 | 20 | 94 | 10 | 0 | 54.8% | 5.0 | PASS |
| [aerial-tv](https://github.com/pengchujin/aerial-tv) | android-app | :app | 2179 | 219 | 177 | 1783 | 0 | 0 | 10.1% | 8.0 | PASS |
| [aerialviews](https://github.com/theothernt/AerialViews) | android-app | :app | 1013 | 185 | 59 | 766 | 3 | 0 | 18.6% | 5.0 | PASS |
| [aether](https://github.com/Zhou-Shilin/Aether) | android-app | :app | 2622 | 308 | 176 | 2137 | 1 | 0 | 11.8% | 12.0 | PASS |
| [agora](https://github.com/newo-ether/Agora) | android-lib | :core:model | 174 | 122 | 3 | 49 | 0 | 0 | 70.1% | 2.0 | PASS |
| [aihub](https://github.com/SilentCoderHere/aihub) | android-app | :app | 207 | 0 | 0 | 207 | 0 | 0 | 0.0% | 0.0 | PASS |
| [alkaa](https://github.com/igorescodro/alkaa) | jvm-lib | :domain | 46 | 25 | 4 | 16 | 1 | 0 | 56.5% | 2.0 | PASS |
| [am-plus-plus](https://github.com/Zennmn/AM-plus-plus) | android-lib | :lyrics | 173 | 106 | 45 | 22 | 0 | 0 | 61.3% | 8.0 | PASS |
| [amber](https://github.com/greenart7c3/Amber) | jvm-lib | :common | 150 | 123 | 15 | 11 | 1 | 0 | 82.7% | 2.0 | PASS |
| [amethyst](https://github.com/vitorpamplona/amethyst) | android-app | :amethyst | 1011 | 89 | 11 | 908 | 3 | 0 | 9.1% | 19.0 | PASS |
| [amplitude](https://github.com/amplitude/Amplitude-Kotlin) | jvm-lib | :analytics-core | 64 | 51 | 8 | 4 | 1 | 0 | 81.2% | 7.0 | PASS |
| [android](https://github.com/wgtunnel/android) | android-app | :app | 621 | 4 | 1 | 616 | 0 | 0 | 0.6% | 1.0 | PASS |
| [android-appcachecleaner](https://github.com/bmx666/android-appcachecleaner) | android-app | :app | 183 | 33 | 34 | 114 | 2 | 0 | 19.1% | 3.0 | PASS |
| [android-authenticator](https://github.com/protonpass/android-authenticator) | android-lib | :business:entries | 12 | 0 | 0 | 12 | 0 | 0 | 0.0% | 1.0 | PASS |
| [android-clean-architecture](https://github.com/AliAsadi/Android-Clean-Architecture) | android-lib | :data | 8 | 4 | 1 | 3 | 0 | 0 | 50.0% | 0.0 | PASS |
| [android-disassembler](https://github.com/yhs0602/Android-Disassembler) | android-app | :app | 317 | 24 | 6 | 287 | 0 | 0 | 7.6% | 1.0 | PASS |
| [android-fhir](https://github.com/google/android-fhir) | android-lib | :workflow | 173 | 82 | 7 | 84 | 0 | 0 | 47.4% | 5.0 | PASS |
| [android-gif-search](https://github.com/jaredsburrows/android-gif-search) | android-app | :app | 26 | 9 | 7 | 10 | 0 | 0 | 34.6% | 2.0 | PASS |
| [android-kotlin-starter](https://github.com/krzdabrowski/android-kotlin-starter) | android-lib | :core | 6 | 0 | 0 | 6 | 0 | 0 | 0.0% | 1.0 | PASS |
| [android-maps-compose](https://github.com/googlemaps/android-maps-compose) | android-lib | :maps-compose-utils | 98 | 35 | 4 | 59 | 0 | 0 | 35.7% | 2.0 | PASS |
| [android-maps-ktx](https://github.com/googlemaps/android-maps-ktx) | android-lib | :maps-ktx | 2 | 0 | 0 | 2 | 0 | 0 | 0.0% | 0.0 | PASS |
| [android-maps-utils](https://github.com/googlemaps/android-maps-utils) | android-lib | :clustering | 149 | 87 | 48 | 13 | 1 | 0 | 59.1% | 9.0 | PASS |
| [android-network-survey](https://github.com/christianrowlands/android-network-survey) | android-app | :networksurvey | 103 | 39 | 11 | 53 | 0 | 0 | 37.9% | 12.0 | PASS |
| [android-nrf-toolbox](https://github.com/nordicsemi/Android-nRF-Toolbox) | android-lib | :profile_parsers | 178 | 64 | 18 | 96 | 0 | 0 | 36.0% | 1.0 | PASS |
| [android-remote-control-mcp](https://github.com/danielealbano/android-remote-control-mcp) | jvm-lib | :privacy | 90 | 70 | 11 | 8 | 1 | 0 | 78.9% | 2.0 | PASS |
| [android-showcase](https://github.com/igorwojda/android-showcase) | android-lib | :feature:album | 56 | 24 | 0 | 32 | 0 | 0 | 42.9% | 3.0 | PASS |
| [android-simpletimetracker](https://github.com/Razeeman/Android-SimpleTimeTracker) | jvm-lib | :domain | 211 | 66 | 7 | 138 | 0 | 0 | 31.3% | 4.0 | PASS |
| [android-storage](https://github.com/sromku/android-storage) | android-lib | :storage | 21 | 17 | 0 | 4 | 0 | 0 | 81.0% | 1.0 | PASS |
| [android-youtube-player](https://github.com/PierfrancescoSoffritti/android-youtube-player) | android-lib | :core | 122 | 1 | 0 | 121 | 0 | 0 | 0.8% | 1.0 | PASS |
| [android_dbinspector](https://github.com/infinum/android_dbinspector) | android-lib | :dbinspector | 214 | 30 | 1 | 181 | 2 | 0 | 15.0% | 3.0 | PASS |
| [androidarchitecture](https://github.com/iammert/AndroidArchitecture) | android-lib | :core:data | 2 | 2 | 0 | 0 | 0 | 0 | 100.0% | 1.0 | PASS |
| [androidbible](https://github.com/yukuku/androidbible) | android-app | :Alkitab | 77 | 15 | 12 | 50 | 0 | 0 | 19.5% | 14.0 | PASS |
| [androidify](https://github.com/android/androidify) | android-lib | :feature:results | 186 | 36 | 7 | 143 | 0 | 0 | 19.4% | 2.0 | PASS |
| [anihyou-android](https://github.com/axiel7/AniHyou-android) | android-lib | :core:model | 206 | 0 | 0 | 206 | 0 | 0 | 0.0% | 1.0 | PASS |
| [anikku](https://github.com/komikku-app/anikku) | android-lib | :domain | 131 | 19 | 7 | 105 | 0 | 0 | 14.5% | 2.0 | PASS |
| [anime-extensions](https://github.com/yuzono/anime-extensions) | android-lib | :core | 165 | 49 | 4 | 112 | 0 | 0 | 29.7% | 1.0 | PASS |
| [aniyomi](https://github.com/aniyomiorg/aniyomi) | android-lib | :domain | 574 | 97 | 36 | 441 | 0 | 0 | 16.9% | 3.0 | PASS |
| [ankidroid](https://github.com/ankidroid/Anki-Android) | jvm-lib | :libanki | 207 | 56 | 19 | 132 | 0 | 0 | 27.1% | 3.0 | PASS |
| [antennapod](https://github.com/AntennaPod/AntennaPod) | android-lib | :parser:feed | 296 | 154 | 43 | 99 | 0 | 0 | 52.0% | 6.0 | PASS |
| [apkupdater](https://github.com/rumboalla/apkupdater) | android-app | :app | 701 | 0 | 0 | 701 | 0 | 0 | 0.0% | 1.0 | PASS |
| [aplayer](https://github.com/rRemix/APlayer) | android-app | :app | 2276 | 156 | 46 | 2064 | 10 | 0 | 7.3% | 9.0 | PASS |
| [apperrorstracking](https://github.com/KitsunePie/AppErrorsTracking) | android-lib | :module-app | 114 | 0 | 0 | 114 | 0 | 0 | 0.0% | 1.0 | PASS |
| [appintro](https://github.com/AppIntro/AppIntro) | android-lib | :appintro | 276 | 7 | 1 | 268 | 0 | 0 | 2.5% | 0.0 | PASS |
| [applocker](https://github.com/iammert/AppLocker) | android-app | :app | 164 | 9 | 0 | 155 | 0 | 0 | 5.5% | 2.0 | PASS |
| [appteka-android](https://github.com/solkin/appteka-android) | android-app | :app | 1007 | 89 | 41 | 877 | 0 | 0 | 8.8% | 2.0 | PASS |
| [appuninstall](https://github.com/venshine/AppUninstall) | jvm-lib | :server | 38 | 30 | 4 | 4 | 0 | 0 | 78.9% | 0.0 | PASS |
| [appupdater](https://github.com/jenly1314/AppUpdater) | android-lib | :app-updater | 17 | 0 | 0 | 17 | 0 | 0 | 0.0% | 1.0 | PASS |
| [appyx](https://github.com/bumble-tech/appyx) | android-lib | :libraries:core | 347 | 154 | 24 | 169 | 0 | 0 | 44.4% | 3.0 | PASS |
| [argosy-launcher](https://github.com/rommapp/argosy-launcher) | android-app | :app | 2 | 0 | 0 | 2 | 0 | 0 | 0.0% | 18.0 | PASS |
| [ashellyou](https://github.com/DP-Hridayan/aShellYou) | android-lib | :core:common | 106 | 49 | 7 | 49 | 1 | 0 | 47.2% | 4.0 | PASS |
| [audiorecorder](https://github.com/Dimowner/AudioRecorder) | android-app | :app | 1533 | 128 | 38 | 1367 | 0 | 0 | 8.3% | 10.0 | PASS |
| [aurorastore](https://github.com/whyorean/AuroraStore) | android-app | :app | 712 | 15 | 9 | 686 | 2 | 0 | 2.4% | 2.0 | PASS |
| [auth0](https://github.com/auth0/Auth0.Android) | android-lib | :auth0 | 20 | 15 | 1 | 2 | 2 | 0 | 85.0% | 13.0 | PASS |
| [auto-dev](https://github.com/phodal/auto-dev) | jvm | :mpp-server | 159 | 15 | 14 | 130 | 0 | 0 | 9.4% | 2.0 | PASS |
| [autoaccounting](https://github.com/AutoAccountingOrg/AutoAccounting) | jvm-lib | :server | 244 | 13 | 2 | 229 | 0 | 0 | 5.3% | 2.0 | PASS |
| [auxio](https://github.com/OxygenCobalt/Auxio) | android-lib | :musikr | 757 | 178 | 19 | 560 | 0 | 0 | 23.5% | 6.0 | PASS |
| [axmanager](https://github.com/fahrez182/AxManager) | android-app | :manager | 852 | 46 | 10 | 793 | 3 | 0 | 5.8% | 4.0 | PASS |
| [azteceditor-android](https://github.com/wordpress-mobile/AztecEditor-Android) | android-lib | :aztec | 80 | 30 | 11 | 39 | 0 | 0 | 37.5% | 10.0 | PASS |
| [bada](https://github.com/kyujin-cho/Bada) | android-app | :app | 553 | 48 | 10 | 495 | 0 | 0 | 8.7% | 3.0 | PASS |
| [bbzq](https://github.com/HSSkyBoy/BBZQ) | android-app | :app | 3022 | 131 | 42 | 2848 | 1 | 0 | 4.4% | 2.0 | PASS |
| [bcr](https://github.com/chenxiaolong/BCR) | android-app | :app | 16 | 0 | 0 | 16 | 0 | 0 | 0.0% | 2.0 | PASS |
| [bika](https://github.com/shizq123/BIKA) | android-lib | :core:network | 2 | 2 | 0 | 0 | 0 | 0 | 100.0% | 3.0 | PASS |
| [binaryeye](https://github.com/markusfisch/BinaryEye) | android-app | :app | 546 | 84 | 44 | 418 | 0 | 0 | 15.4% | 5.0 | PASS |
| [birday](https://github.com/m-i-n-a-r/birday) | android-app | :app | 580 | 27 | 3 | 550 | 0 | 0 | 4.7% | 1.0 | PASS |
| [bitchat-android](https://github.com/permissionlesstech/bitchat-android) | android-app | :app | 226 | 71 | 23 | 131 | 1 | 0 | 31.9% | 11.0 | PASS |
| [bitchord](https://github.com/kushagrasinghx/BitChord) | android-app | :app | 3389 | 588 | 73 | 2724 | 4 | 0 | 17.5% | 13.0 | PASS |
| [bitwarden](https://github.com/bitwarden/android) | android-lib | :network | 72 | 64 | 1 | 7 | 0 | 0 | 88.9% | 1.0 | PASS |
| [blbl](https://github.com/cat3399/blbl) | android-app | :app | 4478 | 109 | 21 | 4348 | 0 | 0 | 2.4% | 2.0 | PASS |
| [blockads-android](https://github.com/pass-with-high-score/blockads-android) | android-app | :app | 191 | 8 | 4 | 179 | 0 | 0 | 4.2% | 3.0 | PASS |
| [blocker](https://github.com/lihenggui/blocker) | android-lib | :core:domain | 96 | 75 | 9 | 10 | 2 | 0 | 80.2% | 4.0 | PASS |
| [braintree](https://github.com/braintree/braintree_android) | android-lib | :BraintreeCore | 180 | 148 | 15 | 17 | 0 | 0 | 82.2% | 4.0 | PASS |
| [buge-app-manager](https://github.com/BugeStudioTeam/Buge-App-Manager) | android-app | :app | 609 | 3 | 0 | 606 | 0 | 0 | 0.5% | 1.0 | PASS |
| [bura](https://github.com/davidtakac/bura) | android-app | :app | 272 | 89 | 15 | 168 | 0 | 0 | 32.7% | 1.0 | PASS |
| [bydmate](https://github.com/AndyShaman/BYDMate) | android-app | :app | 66 | 45 | 6 | 15 | 0 | 0 | 68.2% | 20.0 | PASS |
| [byebyedpi-x-tg](https://github.com/EwenLoy/ByeByeDPI-x-tg) | android-app | :app | 343 | 0 | 0 | 343 | 0 | 0 | 0.0% | 2.0 | PASS |
| [cahier](https://github.com/android/cahier) | android-app | :app | 474 | 82 | 23 | 368 | 1 | 0 | 17.5% | 3.0 | PASS |
| [calendar](https://github.com/kizitonwose/Calendar) | android-lib | :data | 12 | 11 | 0 | 1 | 0 | 0 | 91.7% | 1.0 | PASS |
| [calf](https://github.com/MohamedRejeb/Calf) | jvm-lib | :calf-ui | 309 | 127 | 34 | 148 | 0 | 0 | 41.1% | 5.0 | PASS |
| [candy-browser](https://github.com/sk2andy/candy-browser) | android-app | :app | 1735 | 622 | 43 | 1065 | 5 | 0 | 36.1% | 14.0 | PASS |
| [capod](https://github.com/d4rken-org/capod) | android-app | :app | 190 | 42 | 35 | 109 | 4 | 0 | 24.2% | 8.0 | PASS |
| [capyreader](https://github.com/jocmp/capyreader) | jvm-lib | :mercuryparser | 439 | 177 | 140 | 122 | 0 | 0 | 40.3% | 7.0 | PASS |
| [cash-app-pay](https://github.com/cashapp/cash-app-pay-android-sdk) | android-lib | :core | 141 | 53 | 10 | 76 | 2 | 0 | 39.0% | 9.0 | PASS |
| [charty](https://github.com/hi-manshu/charty) | jvm-lib | :charty | 3681 | 842 | 141 | 2691 | 6 | 1 | 23.0% | 10.0 | PASS |
| [checkout-sheet-kit](https://github.com/Shopify/checkout-sheet-kit-android) | android-lib | :lib | 203 | 178 | 9 | 16 | 0 | 0 | 87.7% | 7.0 | PASS |
| [chucker](https://github.com/ChuckerTeam/chucker) | android-lib | :library | 148 | 32 | 11 | 104 | 1 | 0 | 22.3% | 3.0 | PASS |
| [cleanarchitectureforandroid](https://github.com/EranBoudjnah/CleanArchitectureForAndroid) | android-app | :app | 6 | 2 | 0 | 4 | 0 | 0 | 33.3% | 3.0 | PASS |
| [cleanyourtv-app](https://github.com/udhaykumarbala/cleanyourtv-app) | jvm-lib | :core:flows | 338 | 283 | 31 | 23 | 1 | 0 | 84.0% | 8.0 | PASS |
| [clockyou](https://github.com/you-apps/ClockYou) | android-app | :app | 379 | 3 | 4 | 372 | 0 | 0 | 0.8% | 1.0 | PASS |
| [cloudx](https://github.com/Guang233/CloudX) | android-app | :app | 263 | 36 | 9 | 218 | 0 | 0 | 13.7% | 1.0 | PASS |
| [cloudy](https://github.com/skydoves/Cloudy) | jvm-lib | :cloudy | 816 | 461 | 119 | 234 | 2 | 0 | 56.7% | 6.0 | PASS |
| [codeassist](https://github.com/tyron12233/CodeAssist) | jvm-lib | :android-support | 70 | 47 | 6 | 17 | 0 | 0 | 67.1% | 12.0 | PASS |
| [coffee](https://github.com/mueller-ma/Coffee) | android-app | :app | 27 | 0 | 0 | 27 | 0 | 0 | 0.0% | 0.0 | PASS |
| [coffeegram](https://github.com/phansier/Coffeegram) | jvm | :app | 16 | 0 | 0 | 16 | 0 | 0 | 0.0% | 2.0 | PASS |
| [cofi](https://github.com/rozPierog/Cofi) | android-app | :app | 103 | 0 | 0 | 103 | 0 | 0 | 0.0% | 1.0 | PASS |
| [coil](https://github.com/coil-kt/coil) | jvm-lib | :coil-core | 172 | 81 | 20 | 62 | 9 | 0 | 52.3% | 5.0 | PASS |
| [commons-app](https://github.com/commons-app/apps-android-commons) | android-app | :app | 141 | 65 | 43 | 33 | 0 | 0 | 46.1% | 6.0 | PASS |
| [compose-markdown](https://github.com/jeziellago/compose-markdown) | android-lib | :markdowntext | 93 | 16 | 34 | 43 | 0 | 0 | 17.2% | 1.0 | PASS |
| [compose-playtime](https://github.com/riggaroo/compose-playtime) | android-app | :app | 101 | 0 | 0 | 101 | 0 | 0 | 0.0% | 0.0 | PASS |
| [compose-sonner](https://github.com/dokar3/compose-sonner) | jvm-lib | :sonner | 101 | 47 | 40 | 14 | 0 | 0 | 46.5% | 1.0 | PASS |
| [compose-todo](https://github.com/wisnukurniawan/Compose-ToDo) | android-app | :app | 198 | 15 | 3 | 180 | 0 | 0 | 7.6% | 3.0 | PASS |
| [compose-unstyled](https://github.com/composablehorizons/compose-unstyled) | jvm-lib | :composeunstyled-button | 1 | 0 | 1 | 0 | 0 | 0 | 0.0% | 1.0 | PASS |
| [compose_chat](https://github.com/leavesczy/compose_chat) | android-lib | :base | 11 | 0 | 0 | 11 | 0 | 0 | 0.0% | 0.0 | PASS |
| [connectbot](https://github.com/connectbot/connectbot) | jvm-lib | :ctap2 | 112 | 49 | 23 | 40 | 0 | 0 | 43.8% | 0.0 | PASS |
| [connectyou](https://github.com/you-apps/ConnectYou) | android-app | :app | 202 | 2 | 2 | 198 | 0 | 0 | 1.0% | 0.0 | PASS |
| [convx](https://github.com/cosmictaserdev-creator/Convx) | android-app | :app | 7521 | 407 | 210 | 6904 | 0 | 0 | 5.4% | 35.0 | PASS |
| [coolmallkotlin](https://github.com/Joker-x-dev/CoolMallKotlin) | android-lib | :core:model | 8 | 0 | 0 | 8 | 0 | 0 | 0.0% | 0.0 | PASS |
| [corbind-material](https://github.com/LDRAlighieri/Corbind) | android-lib | :corbind-material | 61 | 34 | 4 | 23 | 0 | 0 | 55.7% | 3.0 | PASS |
| [cosmic-ide](https://github.com/Cosmic-Ide/Cosmic-IDE) | android-lib | :plugin-api | 2 | 0 | 0 | 2 | 0 | 0 | 0.0% | 0.0 | PASS |
| [cresto](https://github.com/Nevodev/Cresto) | android-app | :app | 1026 | 25 | 8 | 993 | 0 | 0 | 2.4% | 1.0 | PASS |
| [cryptomator](https://github.com/cryptomator/android) | android-lib | :domain | 752 | 325 | 27 | 398 | 2 | 0 | 43.5% | 3.0 | PASS |
| [currencies](https://github.com/sal0max/currencies) | android-app | :app | 139 | 17 | 6 | 116 | 0 | 0 | 12.2% | 0.0 | PASS |
| [da-translator](https://github.com/sakusaku3939/DA-Translator) | jvm | :app | 75 | 16 | 0 | 59 | 0 | 0 | 21.3% | 0.0 | PASS |
| [dailytask](https://github.com/AndroidCoderPeng/DailyTask) | android-app | :app | 1154 | 22 | 2 | 1130 | 0 | 0 | 1.9% | 0.0 | PASS |
| [dankchat](https://github.com/flex3r/DankChat) | android-app | :app | 102 | 18 | 4 | 80 | 0 | 0 | 17.6% | 8.0 | PASS |
| [datmusic-android](https://github.com/alashow/datmusic-android) | android-lib | :modules:core-library | 21 | 8 | 7 | 6 | 0 | 0 | 38.1% | 2.0 | PASS |
| [davx5](https://github.com/bitfireAT/davx5-ose) | android-lib | :synctools | 86 | 72 | 9 | 5 | 0 | 0 | 83.7% | 2.0 | PASS |
| [dd-sdk-android](https://github.com/DataDog/dd-sdk-android) | android-lib | :features:dd-sdk-android-trace | 39 | 34 | 2 | 3 | 0 | 0 | 87.2% | 3.0 | PASS |
| [decompose](https://github.com/arkivanov/Decompose) | jvm-lib | :decompose | 248 | 165 | 14 | 62 | 7 | 0 | 69.4% | 8.0 | PASS |
| [deeplinkdispatch](https://github.com/airbnb/DeepLinkDispatch) | jvm-lib | :deeplinkdispatch-base | 821 | 381 | 111 | 321 | 8 | 0 | 47.4% | 1.0 | PASS |
| [deepseek-harness-mobile](https://github.com/sorsama/deepseek-harness-mobile) | jvm-lib | :core | 128 | 115 | 5 | 7 | 0 | 1 | 90.6% | 9.0 | PASS |
| [dekusms-android](https://github.com/dekusms/DekuSMS-Android) | android-app | :app | 84 | 0 | 0 | 84 | 0 | 0 | 0.0% | 1.0 | PASS |
| [delta](https://github.com/supershadoe/delta) | android-lib | :data | 27 | 2 | 1 | 24 | 0 | 0 | 7.4% | 0.0 | PASS |
| [detoxdroid](https://github.com/flxapps/DetoxDroid) | android-app | :app | 1231 | 175 | 82 | 974 | 0 | 0 | 14.2% | 8.0 | PASS |
| [diauto](https://github.com/shihabal3amri/DiAuto) | android-app | :app | 7527 | 391 | 116 | 7020 | 0 | 0 | 5.2% | 5.0 | PASS |
| [diplay](https://github.com/shihabal3amri/DiPlay) | android-lib | :common | 38 | 23 | 4 | 11 | 0 | 0 | 60.5% | 18.0 | PASS |
| [diplay-cn](https://github.com/serein-morii/DiPlay-CN) | android-lib | :shared | 25 | 19 | 6 | 0 | 0 | 0 | 76.0% | 13.0 | PASS |
| [donotnotify](https://github.com/anujja/DoNotNotify) | android-app | :app | 291 | 82 | 16 | 193 | 0 | 0 | 28.2% | 1.0 | PASS |
| [dotsindicator](https://github.com/tommybuonomo/dotsindicator) | android-lib | :viewpagerdotsindicator | 72 | 25 | 21 | 24 | 2 | 0 | 37.5% | 3.0 | PASS |
| [dragon-launcher](https://github.com/Elnix90/Dragon-Launcher) | android-lib | :core:ktx | 42 | 25 | 6 | 11 | 0 | 0 | 59.5% | 4.0 | PASS |
| [droidpad](https://github.com/UmerCodez/DroidPad) | android-app | :app | 207 | 5 | 5 | 197 | 0 | 0 | 2.4% | 1.0 | PASS |
| [dsh-mobile-apk](https://github.com/kelai141/dsh-mobile-apk) | android-app | :app | 740 | 382 | 24 | 333 | 1 | 0 | 51.8% | 8.0 | PASS |
| [duckduckgo](https://github.com/duckduckgo/Android) | android-lib | :common-utils | 378 | 85 | 10 | 283 | 0 | 0 | 22.5% | 2.0 | PASS |
| [easybangumi](https://github.com/easybangumiorg/EasyBangumi) | android-app | :app | 6504 | 511 | 131 | 5860 | 2 | 0 | 7.9% | 5.0 | PASS |
| [echo-music](https://github.com/EchoMusicApp/Echo-Music) | android-app | :app | 560 | 0 | 0 | 560 | 0 | 0 | 0.0% | 3.0 | PASS |
| [element-android](https://github.com/element-hq/element-android) | android-lib | :library:core-utils | 13 | 3 | 0 | 10 | 0 | 0 | 23.1% | 0.0 | PASS |
| [element-x](https://github.com/element-hq/element-x-android) | jvm-lib | :libraries:core | 124 | 39 | 0 | 85 | 0 | 0 | 31.5% | 1.0 | PASS |
| [embrace](https://github.com/embrace-io/embrace-android-sdk) | jvm-lib | :embrace-android-config | 108 | 95 | 6 | 7 | 0 | 0 | 88.0% | 1.0 | PASS |
| [emoji](https://github.com/vanniktech/Emoji) | android-lib | :emoji | 43 | 19 | 2 | 22 | 0 | 0 | 44.2% | 1.0 | PASS |
| [escape-launcher](https://github.com/GeorgeClensy/Escape-Launcher) | android-lib | :core:domain | 19 | 9 | 3 | 7 | 0 | 0 | 47.4% | 0.0 | PASS |
| [essentials](https://github.com/sameerasw/essentials) | android-app | :app | 30492 | 753 | 178 | 29556 | 5 | 0 | 2.5% | 28.0 | PASS |
| [essenty](https://github.com/arkivanov/Essenty) | android-lib | :state-keeper | 18 | 16 | 2 | 0 | 0 | 0 | 88.9% | 0.0 | PASS |
| [expandablebottombar](https://github.com/st235/ExpandableBottomBar) | android-lib | :expandablebottombar | 44 | 5 | 0 | 39 | 0 | 0 | 11.4% | 0.0 | PASS |
| [extensions-source](https://github.com/keiyoushi/extensions-source) | android-lib | :core | 814 | 249 | 31 | 533 | 1 | 0 | 30.7% | 1.0 | PASS |
| [fauxx](https://github.com/digital-grease/fauxx) | android-app | :app | 54 | 28 | 4 | 22 | 0 | 0 | 51.9% | 4.0 | PASS |
| [fdroidclient](https://github.com/f-droid/fdroidclient) | android-app | :app | 237 | 15 | 9 | 212 | 1 | 0 | 6.8% | 9.0 | PASS |
| [feeder](https://github.com/spacecowboy/Feeder) | android-app | :app | 381 | 209 | 55 | 117 | 0 | 0 | 54.9% | 2.0 | PASS |
| [fga](https://github.com/Fate-Grand-Automata/FGA) | jvm-lib | :scripts | 361 | 80 | 12 | 267 | 1 | 1 | 22.5% | 2.0 | PASS |
| [filenavigator](https://github.com/w2sv/FileNavigator) | android-lib | :modules:navigator-domain | 18 | 2 | 0 | 16 | 0 | 0 | 11.1% | 1.0 | PASS |
| [fingerprintjs-android](https://github.com/fingerprintjs/fingerprintjs-android) | android-lib | :fingerprint | 23 | 10 | 2 | 11 | 0 | 0 | 43.5% | 1.0 | PASS |
| [firebase](https://github.com/firebase/firebase-android-sdk) | android-lib | :firebase-sessions | 61 | 50 | 6 | 5 | 0 | 0 | 82.0% | 3.0 | PASS |
| [firebaseui-android](https://github.com/firebase/FirebaseUI-Android) | android-lib | :auth | 30 | 16 | 3 | 9 | 2 | 0 | 60.0% | 9.0 | PASS |
| [flixclusive-downloads](https://github.com/flixclusiveorg/Flixclusive) | android-lib | :domain-downloads | 38 | 23 | 1 | 14 | 0 | 0 | 60.5% | 2.0 | PASS |
| [floatingx](https://github.com/Petterpx/FloatingX) | android-lib | :floatingx-core | 90 | 62 | 17 | 11 | 0 | 0 | 68.9% | 3.0 | PASS |
| [florisboard](https://github.com/florisboard/florisboard) | jvm-lib | :lib:kotlin | 68 | 30 | 5 | 30 | 3 | 0 | 48.5% | 1.0 | PASS |
| [fosswallet](https://github.com/SeineEloquenz/fosswallet) | android-app | :app | 284 | 105 | 19 | 160 | 0 | 0 | 37.0% | 4.0 | PASS |
| [fractalandroid](https://github.com/Fractal-Compute-Orchestrations/FractalAndroid) | android-app | :app | 154 | 0 | 0 | 154 | 0 | 0 | 0.0% | 1.0 | PASS |
| [fragmject](https://github.com/miaowmiaow/fragmject) | android-lib | :core:domain | 65 | 45 | 7 | 13 | 0 | 0 | 69.2% | 0.0 | PASS |
| [freeotpplus](https://github.com/helloworld1/FreeOTPPlus) | android-app | :app | 300 | 22 | 2 | 276 | 0 | 0 | 7.3% | 1.0 | PASS |
| [frp-android](https://github.com/AceDroidX/frp-Android) | android-app | :app | 77 | 0 | 0 | 77 | 0 | 0 | 0.0% | 0.0 | PASS |
| [gamedge](https://github.com/mars885/gamedge) | jvm-lib | :common-domain | 7 | 3 | 0 | 4 | 0 | 0 | 42.9% | 1.0 | PASS |
| [gloom](https://github.com/MateriiApps/Gloom) | jvm-lib | :lint:rules | 6 | 4 | 0 | 2 | 0 | 0 | 66.7% | 0.0 | PASS |
| [goodview](https://github.com/venshine/GoodView) | android-lib | :goodview | 20 | 8 | 11 | 1 | 0 | 0 | 40.0% | 0.0 | PASS |
| [gpstest](https://github.com/barbeau/gpstest) | android-lib | :library | 568 | 225 | 45 | 297 | 1 | 0 | 39.8% | 3.0 | PASS |
| [gpt_mobile](https://github.com/Taewan-P/gpt_mobile) | android-app | :app | 171 | 102 | 16 | 45 | 8 | 0 | 64.3% | 8.0 | PASS |
| [greenstash](https://github.com/Pool-Of-Tears/GreenStash) | android-app | :app | 152 | 0 | 0 | 152 | 0 | 0 | 0.0% | 1.0 | PASS |
| [hawk](https://github.com/orhanobut/hawk) | android-lib | :hawk | 95 | 35 | 2 | 58 | 0 | 0 | 36.8% | 0.0 | PASS |
| [hilight-studio](https://github.com/DhananjayBhosale/hilight-studio) | android-app | :app | 767 | 248 | 25 | 494 | 0 | 0 | 32.3% | 3.0 | PASS |
| [home-assistant](https://github.com/home-assistant/android) | android-lib | :common | 144 | 59 | 6 | 72 | 6 | 1 | 45.5% | 8.0 | PASS |
| [homedroid](https://github.com/sudiptacmd/homedroid) | android-app | :app | 2477 | 654 | 130 | 1687 | 6 | 0 | 26.6% | 4.0 | PASS |
| [horologist](https://github.com/google/horologist) | android-lib | :media:audio-ui | 72 | 25 | 18 | 29 | 0 | 0 | 34.7% | 3.0 | PASS |
| [hotwire-native-android](https://github.com/hotwired/hotwire-native-android) | android-lib | :core | 78 | 59 | 16 | 3 | 0 | 0 | 75.6% | 2.0 | PASS |
| [hyperbridge](https://github.com/D4vidDf/HyperBridge) | android-app | :app | 2527 | 420 | 89 | 2016 | 2 | 0 | 16.7% | 4.0 | PASS |
| [ical4android](https://github.com/bitfireAT/ical4android) | android-lib | :ical4android | 751 | 59 | 18 | 674 | 0 | 0 | 7.9% | 1.0 | PASS |
| [idlefantasy](https://github.com/tristinbaker/IdleFantasy) | android-app | :app | 1627 | 150 | 67 | 1410 | 0 | 0 | 9.2% | 9.0 | PASS |
| [imagetoolbox](https://github.com/T8RIN/ImageToolbox) | android-lib | :feature:filters | 418 | 174 | 2 | 242 | 0 | 0 | 41.6% | 8.0 | PASS |
| [inure](https://github.com/Hamza417/Inure) | android-app | :app | 15575 | 0 | 0 | 15575 | 0 | 0 | 0.0% | 3.0 | PASS |
| [ivy-wallet](https://github.com/Ivy-Apps/ivy-wallet) | android-lib | :shared:data:core | 37 | 24 | 1 | 12 | 0 | 0 | 64.9% | 3.0 | PASS |
| [jerboa](https://github.com/LemmyNet/jerboa) | android-app | :app | 279 | 70 | 13 | 196 | 0 | 0 | 25.1% | 2.0 | PASS |
| [jetpack-camera-app](https://github.com/google/jetpack-camera-app) | android-lib | :core:camera | 110 | 15 | 0 | 95 | 0 | 0 | 13.6% | 3.0 | PASS |
| [jetpack-compose-playground](https://github.com/Foso/Jetpack-Compose-Playground) | android-app | :app | 20 | 0 | 0 | 20 | 0 | 0 | 0.0% | 0.0 | PASS |
| [kdeconnect-android](https://github.com/KDE/kdeconnect-android) | android-app | : | 2883 | 260 | 37 | 2585 | 1 | 0 | 9.1% | 8.0 | PASS |
| [keepalive](https://github.com/keepalivedev/KeepAlive) | android-app | :app | 28 | 11 | 4 | 12 | 1 | 0 | 42.9% | 16.0 | PASS |
| [keepassdx](https://github.com/Kunzisoft/KeePassDX) | android-lib | :database | 545 | 235 | 17 | 289 | 4 | 0 | 43.9% | 3.0 | PASS |
| [kermit](https://github.com/touchlab/Kermit) | jvm-lib | :kermit-ir-plugin | 4 | 2 | 1 | 1 | 0 | 0 | 50.0% | 1.0 | PASS |
| [ketch](https://github.com/linroid/Ketch) | jvm-lib | :library:core | 133 | 98 | 12 | 19 | 4 | 0 | 76.7% | 8.0 | PASS |
| [ketch-khushpanchal](https://github.com/khushpanchal/Ketch) | android-lib | :ketch | 44 | 0 | 0 | 44 | 0 | 0 | 0.0% | 0.0 | PASS |
| [keyguard-app](https://github.com/AChep/keyguard-app) | jvm-lib | :detektRules | 127 | 104 | 7 | 16 | 0 | 0 | 81.9% | 5.0 | PASS |
| [kiwix](https://github.com/kiwix/kiwix-android) | android-lib | :core | 36 | 29 | 5 | 2 | 0 | 0 | 80.6% | 5.0 | PASS |
| [koda](https://github.com/Ivorisnoob/Koda) | android-app | :app | 642 | 106 | 24 | 512 | 0 | 0 | 16.5% | 14.0 | PASS |
| [koler](https://github.com/Chooloo/koler) | android-lib | :chooloolib | 47 | 4 | 0 | 43 | 0 | 0 | 8.5% | 0.0 | PASS |
| [komikku](https://github.com/komikku-app/komikku) | android-lib | :domain | 128 | 45 | 6 | 77 | 0 | 0 | 35.2% | 2.0 | PASS |
| [konfetti](https://github.com/DanielMartinus/Konfetti) | jvm-lib | :konfetti:core | 54 | 33 | 13 | 8 | 0 | 0 | 61.1% | 0.0 | PASS |
| [korge](https://github.com/korlibs/korge) | jvm-lib | :korge-ipc | 153 | 43 | 31 | 79 | 0 | 0 | 28.1% | 2.0 | PASS |
| [kori](https://github.com/YangDai2003/Kori) | jvm-lib | :composeApp | 5 | 0 | 0 | 5 | 0 | 0 | 0.0% | 2.0 | PASS |
| [kreate](https://github.com/knighthat/Kreate) | android-lib | :database | 86 | 70 | 3 | 12 | 1 | 0 | 82.6% | 4.0 | PASS |
| [kscan](https://github.com/ismai117/KScan) | jvm-lib | :kscan | 46 | 24 | 8 | 14 | 0 | 0 | 52.2% | 1.0 | PASS |
| [ktor-chat](https://github.com/ktorio/ktor-chat) | jvm-app | :server:rest | 44 | 12 | 1 | 31 | 0 | 0 | 27.3% | 1.0 | PASS |
| [kvaesitso](https://github.com/MM2-0/kvaesitso) | android-lib | :core:base | 116 | 81 | 27 | 8 | 0 | 0 | 69.8% | 0.0 | PASS |
| [labs-archiveassistant](https://github.com/LYiHub/labs-ArchiveAssistant) | android-app | :app | 665 | 131 | 26 | 508 | 0 | 0 | 19.7% | 1.0 | PASS |
| [lavenderphotos](https://github.com/kaii-lb/LavenderPhotos) | android-app | :app | 1805 | 18 | 7 | 1779 | 1 | 0 | 1.1% | 2.0 | PASS |
| [lawnicons](https://github.com/LawnchairLauncher/lawnicons) | android-app | :app | 22 | 0 | 0 | 22 | 0 | 0 | 0.0% | 2.0 | PASS |
| [leakcanary](https://github.com/square/leakcanary) | jvm-lib | :shark:shark-graph | 878 | 559 | 103 | 193 | 23 | 0 | 66.3% | 6.0 | PASS |
| [legado-e](https://github.com/Luoyacheng/legado-E) | android-app | :app | 20977 | 0 | 0 | 20977 | 0 | 0 | 0.0% | 3.0 | PASS |
| [lemniscate](https://github.com/VladimirWrites/Lemniscate) | android-lib | :lemniscate | 80 | 67 | 7 | 6 | 0 | 0 | 83.8% | 1.0 | PASS |
| [leon](https://github.com/leon-cleaning-services/leon) | jvm-lib | :core-domain | 39 | 36 | 2 | 1 | 0 | 0 | 92.3% | 2.0 | PASS |
| [librefind](https://github.com/jksalcedo/librefind) | android-app | :app | 353 | 10 | 5 | 338 | 0 | 0 | 2.8% | 1.0 | PASS |
| [libresudoku](https://github.com/kaajjo/LibreSudoku) | android-app | :app | 15 | 0 | 0 | 15 | 0 | 0 | 0.0% | 1.0 | PASS |
| [libretube](https://github.com/libre-tube/LibreTube) | android-app | :app | 3255 | 64 | 6 | 3185 | 0 | 0 | 2.0% | 1.0 | PASS |
| [lightning-browser](https://github.com/anthonycr/Lightning-Browser) | android-app | :app | 1347 | 81 | 15 | 1251 | 0 | 0 | 6.0% | 3.0 | PASS |
| [lightnovelreader](https://github.com/dmzz-yyhyy/LightNovelReader) | jvm-lib | :epub | 57 | 26 | 8 | 23 | 0 | 0 | 45.6% | 0.0 | PASS |
| [linkora](https://github.com/LinkoraApp/Linkora) | jvm-lib | :shared | 562 | 43 | 31 | 488 | 0 | 0 | 7.7% | 5.0 | PASS |
| [lissen-android](https://github.com/GrakovNe/lissen-android) | android-app | :app | 22 | 19 | 1 | 2 | 0 | 0 | 86.4% | 3.0 | PASS |
| [litube](https://github.com/HydeYYHH/Litube) | android-app | :app | 116 | 31 | 11 | 73 | 1 | 0 | 27.6% | 10.0 | PASS |
| [local-dream](https://github.com/xororz/local-dream) | android-app | :app | 3138 | 23 | 6 | 3109 | 0 | 0 | 0.7% | 4.0 | PASS |
| [look4sat](https://github.com/rt-bishop/Look4Sat) | jvm-lib | :core:domain | 3313 | 366 | 886 | 2059 | 2 | 0 | 11.1% | 1.0 | PASS |
| [lyrico](https://github.com/Replica0110/Lyrico) | android-app | :lyrico-app | 2136 | 258 | 59 | 1818 | 1 | 0 | 12.1% | 5.0 | PASS |
| [lyricon](https://github.com/tomakino/lyricon) | android-lib | :common | 281 | 66 | 70 | 145 | 0 | 0 | 23.5% | 1.0 | PASS |
| [magicwx](https://github.com/Pangu-Immortal/MagicWX) | android-app | :app | 711 | 84 | 19 | 606 | 2 | 0 | 12.1% | 1.0 | PASS |
| [masked-edittext](https://github.com/pinball83/Masked-Edittext) | android-lib | :masked-edittext | 95 | 40 | 26 | 26 | 3 | 0 | 45.3% | 4.0 | PASS |
| [maskwechat](https://github.com/Mingyueyixi/MaskWechat) | android-app | :app | 261 | 0 | 1 | 260 | 0 | 0 | 0.0% | 1.0 | PASS |
| [materialshowcaseview](https://github.com/deano2390/MaterialShowcaseView) | android-lib | :library | 125 | 58 | 50 | 16 | 1 | 0 | 47.2% | 8.0 | PASS |
| [medtimer](https://github.com/Futsch1/medTimer) | android-lib | :feature:ui | 371 | 85 | 52 | 233 | 1 | 0 | 23.2% | 5.0 | PASS |
| [medusa](https://github.com/Trendyol/medusa) | android-lib | :medusa | 31 | 24 | 3 | 4 | 0 | 0 | 77.4% | 1.0 | PASS |
| [melo](https://github.com/aarush-io/melo) | android | :app | 6187 | 561 | 292 | 5326 | 8 | 0 | 9.2% | 8.0 | PASS |
| [melonds-android](https://github.com/rafaelvcaetano/melonDS-android) | android-app | :app | 4032 | 12 | 2 | 4018 | 0 | 0 | 0.3% | 5.0 | PASS |
| [meshtastic-android](https://github.com/meshtastic/Meshtastic-Android) | jvm-lib | :core:model | 1212 | 833 | 65 | 313 | 0 | 1 | 68.8% | 8.0 | PASS |
| [metaradar](https://github.com/BLE-Research-Group/MetaRadar) | android-app | :app | 409 | 5 | 0 | 404 | 0 | 0 | 1.2% | 1.0 | PASS |
| [miauto](https://github.com/PiggyBackBayonet/MiAuto) | android-app | :app | 7316 | 349 | 64 | 6903 | 0 | 0 | 4.8% | 4.0 | PASS |
| [midis2jam2](https://github.com/wyskoj/midis2jam2) | jvm-lib | :asset-tools | 49 | 31 | 9 | 9 | 0 | 0 | 63.3% | 2.0 | PASS |
| [mihon](https://github.com/mihonapp/mihon) | android-lib | :domain | 458 | 275 | 93 | 80 | 10 | 0 | 62.2% | 5.0 | PASS |
| [milinknfc](https://github.com/XFY9326/MiLinkNFC) | jvm-lib | :XiaomiNFCProtocol | 34 | 11 | 2 | 21 | 0 | 0 | 32.4% | 0.0 | PASS |
| [minimalistweather](https://github.com/ByronNote/MinimalistWeather) | jvm-lib | :domain | 8 | 5 | 0 | 3 | 0 | 0 | 62.5% | 0.0 | PASS |
| [miuinativenotifyicon](https://github.com/fankes/MIUINativeNotifyIcon) | android-app | :app | 397 | 0 | 0 | 397 | 0 | 0 | 0.0% | 1.0 | PASS |
| [miwu](https://github.com/sky130/MiWu) | android-app | :app | 115 | 1 | 0 | 114 | 0 | 0 | 0.9% | 1.0 | PASS |
| [mobile-harness](https://github.com/techjarves/Mobile-Harness) | android-app | :app | 1641 | 198 | 51 | 1390 | 2 | 0 | 12.2% | 3.0 | PASS |
| [mobilerun-portal](https://github.com/droidrun/mobilerun-portal) | android-app | :app | 1009 | 419 | 52 | 536 | 2 | 0 | 41.7% | 7.0 | PASS |
| [modern-apps](https://github.com/vayun-mathur/Modern-Apps) | android-lib | :library:network | 121 | 83 | 25 | 13 | 0 | 0 | 68.6% | 11.0 | PASS |
| [moememosandroid](https://github.com/mudkipme/MoeMemosAndroid) | android-app | :app | 1607 | 199 | 54 | 1351 | 2 | 1 | 12.5% | 1.0 | PASS |
| [monogram](https://github.com/monogram-android/monogram) | jvm-lib | :core:models | 618 | 314 | 74 | 223 | 7 | 0 | 51.9% | 3.0 | PASS |
| [motionshot](https://github.com/AhmadHassan-BTed/MotionShot) | android-app | :app | 601 | 49 | 39 | 513 | 0 | 0 | 8.2% | 0.0 | PASS |
| [mpandroidchart](https://github.com/PhilJay/MPAndroidChart) | android-lib | :MPChartLib | 206 | 79 | 21 | 106 | 0 | 0 | 38.3% | 0.0 | PASS |
| [mvvm-architecture-android](https://github.com/amitshekhariitbhu/MVVM-Architecture-Android) | android-app | :app | 2 | 0 | 0 | 2 | 0 | 0 | 0.0% | 0.0 | PASS |
| [mvvmtemplate](https://github.com/Drjacky/MVVMTemplate) | android-lib | :feature:products | 10 | 3 | 0 | 7 | 0 | 0 | 30.0% | 1.0 | PASS |
| [napier](https://github.com/AAkira/Napier) | jvm-lib | :napier | 8 | 3 | 3 | 2 | 0 | 0 | 37.5% | 1.0 | PASS |
| [neko](https://github.com/nekomangaorg/Neko) | android-app | :app | 1173 | 223 | 40 | 910 | 0 | 0 | 19.0% | 9.0 | PASS |
| [neriplayer](https://github.com/cwuom/NeriPlayer) | android-app | :app | 205 | 79 | 17 | 109 | 0 | 0 | 38.5% | 28.0 | PASS |
| [networkswitch](https://github.com/aunchagaonkar/NetworkSwitch) | android-app | :app | 39 | 4 | 2 | 33 | 0 | 0 | 10.3% | 1.0 | PASS |
| [newpipe](https://github.com/TeamNewPipe/NewPipe) | android-app | :app | 428 | 105 | 15 | 308 | 0 | 0 | 24.5% | 3.0 | PASS |
| [nextcloud](https://github.com/nextcloud/android) | android-app | :app | 90 | 60 | 8 | 22 | 0 | 0 | 66.7% | 4.0 | PASS |
| [nextcloud-news](https://github.com/nextcloud/news-android) | android-app | :News-Android-App | 364 | 56 | 24 | 279 | 5 | 0 | 16.8% | 3.0 | PASS |
| [nextcloud-talk](https://github.com/nextcloud/talk-android) | android-app | :app | 70 | 60 | 0 | 10 | 0 | 0 | 85.7% | 4.0 | PASS |
| [nextplayer](https://github.com/anilbeesetti/nextplayer) | android-lib | :feature:player | 141 | 42 | 13 | 86 | 0 | 0 | 29.8% | 9.0 | PASS |
| [notify](https://github.com/aritra-tech/Notify) | android-app | :app | 87 | 0 | 0 | 87 | 0 | 0 | 0.0% | 1.0 | PASS |
| [nova-android](https://github.com/confeden/Nova-Android) | android-app | :app | 6428 | 479 | 159 | 5790 | 0 | 0 | 7.5% | 11.0 | PASS |
| [nowinandroid](https://github.com/android/nowinandroid) | android-lib | :core:data | 9 | 2 | 2 | 5 | 0 | 0 | 22.2% | 2.0 | PASS |
| [npatch](https://github.com/7723mod/NPatch) | jvm-lib | :patch | 53 | 0 | 0 | 53 | 0 | 0 | 0.0% | 1.0 | PASS |
| [nucleus](https://github.com/NucleusFramework/Nucleus) | jvm-lib | :core-runtime | 113 | 61 | 22 | 30 | 0 | 0 | 54.0% | 2.0 | PASS |
| [okhttp](https://github.com/square/okhttp) | jvm-lib | :logging-interceptor | 50 | 41 | 9 | 0 | 0 | 0 | 82.0% | 1.0 | PASS |
| [okta-idx](https://github.com/okta/okta-mobile-kotlin) | android-lib | :okta-idx-kotlin | 174 | 87 | 38 | 48 | 1 | 0 | 50.6% | 7.0 | PASS |
| [olauncher](https://github.com/tanujnotes/Olauncher) | android-app | :app | 898 | 8 | 0 | 890 | 0 | 0 | 0.9% | 0.0 | PASS |
| [omalauncher](https://github.com/SimonSchubert/omalauncher) | android-lib | :owl | 477 | 350 | 77 | 45 | 5 | 0 | 74.4% | 8.0 | PASS |
| [onebox](https://github.com/wangzhishou/OneBox) | android-lib | :feature:chess | 512 | 132 | 30 | 347 | 3 | 0 | 26.4% | 7.0 | PASS |
| [onebusaway](https://github.com/OneBusAway/onebusaway-android) | android-app | :onebusaway-android | 555 | 222 | 36 | 297 | 0 | 0 | 40.0% | 3.0 | PASS |
| [open-autoglm-android](https://github.com/xinzezhu/Open-AutoGLM-Android) | android-app | :app | 153 | 0 | 0 | 153 | 0 | 0 | 0.0% | 1.0 | PASS |
| [opendocument.droid](https://github.com/opendocument-app/OpenDocument.droid) | android-app | :app | 272 | 25 | 0 | 247 | 0 | 0 | 9.2% | 0.0 | PASS |
| [openhc](https://github.com/GGBondLab/OpenHC) | jvm-lib | :core:common | 128 | 109 | 15 | 2 | 2 | 0 | 86.7% | 1.0 | PASS |
| [openshelf](https://github.com/wingedpanther/openshelf) | android-app | :app | 314 | 26 | 2 | 286 | 0 | 0 | 8.3% | 1.0 | PASS |
| [opentune](https://github.com/justshivv/Opentune) | android-app | :app | 162 | 27 | 43 | 92 | 0 | 0 | 16.7% | 10.0 | PASS |
| [orbot-android](https://github.com/guardianproject/orbot-android) | android-app | :app | 314 | 15 | 0 | 299 | 0 | 0 | 4.8% | 1.0 | PASS |
| [orion-store](https://github.com/RookieEnough/Orion-Store) | android-app | :app | 1410 | 96 | 148 | 1166 | 0 | 0 | 6.8% | 9.0 | PASS |
| [otel-android](https://github.com/open-telemetry/opentelemetry-android) | android-lib | :core | 35 | 35 | 0 | 0 | 0 | 0 | 100.0% | 4.0 | PASS |
| [otphelper](https://github.com/jd1378/otphelper) | android-app | :app | 148 | 9 | 1 | 138 | 0 | 0 | 6.1% | 1.0 | PASS |
| [owncloud](https://github.com/owncloud/android) | android-lib | :owncloudDomain | 48 | 17 | 0 | 31 | 0 | 0 | 35.4% | 2.0 | PASS |
| [pachli](https://github.com/pachli/pachli-android) | android-lib | :core:network | 132 | 96 | 15 | 21 | 0 | 0 | 72.7% | 3.0 | PASS |
| [paintroid](https://github.com/Catrobat/Paintroid) | android-lib | :Paintroid | 662 | 51 | 19 | 592 | 0 | 0 | 7.7% | 1.0 | PASS |
| [papa](https://github.com/square/papa) | android-lib | :papa | 103 | 22 | 4 | 77 | 0 | 0 | 21.4% | 1.0 | PASS |
| [paperize](https://github.com/Anthonyy232/Paperize) | android-app | :app | 896 | 175 | 39 | 680 | 2 | 0 | 19.8% | 3.0 | PASS |
| [parchment](https://github.com/AhmadHassan-BTed/Parchment) | android-app | :app | 44 | 0 | 0 | 44 | 0 | 0 | 0.0% | 1.0 | PASS |
| [paris](https://github.com/airbnb/paris) | jvm-lib | :paris-processor | 486 | 13 | 1 | 472 | 0 | 0 | 2.7% | 1.0 | PASS |
| [payload-dumper-compose](https://github.com/rcmiku/Payload-Dumper-Compose) | android-app | :app | 42 | 0 | 0 | 42 | 0 | 0 | 0.0% | 0.0 | PASS |
| [pdf-viewer](https://github.com/afreakyelf/Pdf-Viewer) | android-lib | :pdfViewer | 164 | 3 | 1 | 160 | 0 | 0 | 1.8% | 0.0 | PASS |
| [pdf_tools](https://github.com/Karna14314/Pdf_Tools) | android-app | :app | 1412 | 34 | 62 | 1316 | 0 | 0 | 2.4% | 3.0 | PASS |
| [peopleinspace](https://github.com/joreilly/PeopleInSpace) | android-app | :app | 25 | 2 | 0 | 23 | 0 | 0 | 8.0% | 4.0 | PASS |
| [peristyle](https://github.com/Hamza417/Peristyle) | android-app | :app | 539 | 0 | 0 | 539 | 0 | 0 | 0.0% | 1.0 | PASS |
| [permission-flow-android](https://github.com/PatilShreyas/permission-flow-android) | android-lib | :permission-flow | 9 | 9 | 0 | 0 | 0 | 0 | 100.0% | 1.0 | PASS |
| [persian-calendar](https://github.com/persian-calendar/persian-calendar) | android-app | :PersianCalendar | 1476 | 76 | 36 | 1362 | 2 | 0 | 5.3% | 5.0 | PASS |
| [phoenix](https://github.com/ACINQ/phoenix) | android-app | :phoenix-android | 640 | 4 | 0 | 636 | 0 | 0 | 0.6% | 43.0 | PASS |
| [photoeditor](https://github.com/burhanrashid52/PhotoEditor) | android-lib | :photoeditor | 431 | 12 | 8 | 411 | 0 | 0 | 2.8% | 1.0 | PASS |
| [photok](https://github.com/leonlatsch/Photok) | android-app | :app | 439 | 56 | 9 | 373 | 1 | 0 | 13.0% | 5.0 | PASS |
| [pix-ezviewer](https://github.com/ultranity/Pix-EzViewer) | android-app | :app | 1586 | 393 | 29 | 1162 | 2 | 0 | 24.9% | 8.0 | PASS |
| [plume_launcher](https://github.com/aradhyas8/Plume_Launcher) | android-app | :app | 1405 | 258 | 46 | 1101 | 0 | 0 | 18.4% | 3.0 | PASS |
| [plusplusbattery](https://github.com/dijia1124/PlusPlusBattery) | android-app | :app | 116 | 0 | 1 | 115 | 0 | 0 | 0.0% | 1.0 | PASS |
| [pocket-casts](https://github.com/Automattic/pocket-casts-android) | android-lib | :modules:services:utils | 553 | 196 | 7 | 347 | 3 | 0 | 36.0% | 9.0 | PASS |
| [podaura](https://github.com/SkyD666/PodAura) | jvm-lib | :downloader | 54 | 30 | 6 | 12 | 6 | 0 | 66.7% | 7.0 | PASS |
| [podroid](https://github.com/ExTV/Podroid) | android-app | :app | 3230 | 846 | 137 | 2241 | 6 | 0 | 26.4% | 4.0 | PASS |
| [pokeclaw](https://github.com/agents-io/PokeClaw) | android-app | :app | 1157 | 52 | 12 | 1093 | 0 | 0 | 4.5% | 1.0 | PASS |
| [pokedex](https://github.com/skydoves/Pokedex) | android-lib | :core-data | 1 | 1 | 0 | 0 | 0 | 0 | 100.0% | 0.0 | PASS |
| [posthog](https://github.com/PostHog/posthog-android) | jvm-lib | :posthog | 32 | 22 | 2 | 8 | 0 | 0 | 68.8% | 15.0 | PASS |
| [precompose](https://github.com/Tlaster/PreCompose) | jvm-lib | :precompose | 91 | 48 | 10 | 32 | 1 | 0 | 53.8% | 2.0 | PASS |
| [presently](https://github.com/alisonthemonster/Presently) | android-app | :app | 144 | 70 | 26 | 47 | 1 | 0 | 49.3% | 34.0 | PASS |
| [printooth](https://github.com/mazenrashed/Printooth) | android-lib | :printooth | 85 | 0 | 0 | 85 | 0 | 0 | 0.0% | 0.0 | PASS |
| [prune-debloater](https://github.com/cyb3rl00m/prune-debloater) | android-app | :app | 313 | 76 | 17 | 220 | 0 | 0 | 24.3% | 1.0 | PASS |
| [purehub](https://github.com/shoyrulove-dev/PureHub) | android-app | :app | 1470 | 153 | 108 | 1209 | 0 | 0 | 10.4% | 13.0 | PASS |
| [qalculate-android](https://github.com/jherkenhoff/qalculate-android) | jvm | :app | 162 | 17 | 1 | 144 | 0 | 0 | 10.5% | 1.0 | PASS |
| [quick-search](https://github.com/teja2495/quick-search) | android-app | :app | 6931 | 658 | 165 | 6102 | 6 | 0 | 9.6% | 38.0 | PASS |
| [quicknovel](https://github.com/LagradOst/QuickNovel) | android-app | :app | 3941 | 0 | 0 | 3941 | 0 | 0 | 0.0% | 2.0 | PASS |
| [quran-android](https://github.com/quran/quran_android) | android-app | :app | 183 | 108 | 15 | 60 | 0 | 0 | 59.0% | 20.0 | PASS |
| [quranapp](https://github.com/AlfaazPlus/QuranApp) | android-app | :app | 2255 | 56 | 6 | 2193 | 0 | 0 | 2.5% | 2.0 | PASS |
| [radiography](https://github.com/square/radiography) | android-lib | :radiography | 224 | 68 | 15 | 140 | 1 | 0 | 30.8% | 7.0 | PASS |
| [readrops](https://github.com/readrops/Readrops) | android-lib | :api | 83 | 79 | 1 | 3 | 0 | 0 | 95.2% | 1.0 | PASS |
| [readyou](https://github.com/ReadYouApp/ReadYou) | android-app | :app | 227 | 22 | 5 | 200 | 0 | 0 | 9.7% | 7.0 | PASS |
| [recurringexpensetracker](https://github.com/DennisBauer/RecurringExpenseTracker) | jvm-lib | :shared | 184 | 52 | 17 | 112 | 3 | 0 | 29.9% | 2.0 | PASS |
| [reef](https://github.com/aload0/Reef) | android-app | :Reef | 430 | 2 | 0 | 428 | 0 | 0 | 0.5% | 21.0 | PASS |
| [renjana](https://github.com/josskixg/renjana) | android-app | :app | 606 | 5 | 0 | 601 | 0 | 0 | 0.8% | 3.0 | PASS |
| [retrofit-adapters-result](https://github.com/skydoves/retrofit-adapters) | jvm-lib | :retrofit-adapters-result | 4 | 2 | 0 | 2 | 0 | 0 | 50.0% | 14.0 | PASS |
| [rex-player](https://github.com/mpvRex/REX-Player) | android-app | :app | 2559 | 225 | 59 | 2269 | 6 | 0 | 9.0% | 10.0 | PASS |
| [ribs](https://github.com/uber/RIBs) | jvm-lib | :libraries:rib-base | 90 | 50 | 11 | 28 | 1 | 0 | 56.7% | 28.0 | PASS |
| [rikkahub](https://github.com/rikkahub/rikkahub) | android-lib | :ai | 1566 | 956 | 176 | 424 | 10 | 0 | 61.7% | 3.0 | PASS |
| [root-my-pixel](https://github.com/alex193a/Root-My-Pixel) | jvm | :app | 104 | 21 | 0 | 83 | 0 | 0 | 20.2% | 2.0 | PASS |
| [rootencoder](https://github.com/pedroSG94/RootEncoder) | android-lib | :rtmp | 17 | 9 | 2 | 6 | 0 | 0 | 52.9% | 0.0 | PASS |
| [rootlessstore](https://github.com/Resilien-Mobile/RootlessStore) | android-lib | :data | 120 | 3 | 0 | 117 | 0 | 0 | 2.5% | 3.0 | PASS |
| [rtsp-client-android](https://github.com/alexeyvasilyev/rtsp-client-android) | android-lib | :library-client-rtsp | 225 | 38 | 10 | 177 | 0 | 0 | 16.9% | 3.0 | PASS |
| [sandwich](https://github.com/skydoves/sandwich) | jvm-lib | :sandwich-retrofit | 56 | 26 | 4 | 26 | 0 | 0 | 46.4% | 2.0 | PASS |
| [sceneview](https://github.com/sceneview/sceneview) | jvm-lib | :sceneview-core | 4953 | 3183 | 1231 | 500 | 39 | 0 | 65.1% | 7.0 | PASS |
| [scrcpyforandroid](https://github.com/Miuzarte/ScrcpyForAndroid) | android-app | :app | 1188 | 11 | 1 | 1176 | 0 | 0 | 0.9% | 16.0 | PASS |
| [screenshottile](https://github.com/cvzi/ScreenshotTile) | android-app | :app | 507 | 9 | 4 | 494 | 0 | 0 | 1.8% | 37.0 | PASS |
| [screenstream](https://github.com/dkrivoruchko/ScreenStream) | android-lib | :streaming:mjpeg | 14 | 7 | 5 | 2 | 0 | 0 | 50.0% | 9.0 | PASS |
| [sdmaid-se](https://github.com/d4rken-org/sdmaid-se) | android-lib | :app-common-data | 40 | 7 | 0 | 33 | 0 | 0 | 17.5% | 11.0 | PASS |
| [seedvault](https://github.com/seedvault-app/seedvault) | android-lib | :storage:lib | 339 | 89 | 45 | 204 | 1 | 0 | 26.5% | 8.0 | PASS |
| [segment](https://github.com/segmentio/analytics-kotlin) | jvm-lib | :core | 181 | 107 | 18 | 54 | 0 | 2 | 59.8% | 9.0 | PASS |
| [sensey](https://github.com/nisrulz/sensey) | android-lib | :sensey | 223 | 116 | 62 | 45 | 0 | 0 | 52.0% | 11.0 | PASS |
| [session-android](https://github.com/session-foundation/session-android) | android-app | :app | 195 | 24 | 4 | 167 | 0 | 0 | 12.3% | 30.0 | PASS |
| [shappky](https://github.com/YasserNull/shappky) | android-app | :app | 506 | 2 | 0 | 504 | 0 | 0 | 0.4% | 0.0 | PASS |
| [shizuku-next](https://github.com/rushiranpise/Shizuku-Next) | android-app | :manager | 370 | 0 | 0 | 370 | 0 | 0 | 0.0% | 2.0 | PASS |
| [shizukuplus](https://github.com/thejaustin/ShizukuPlus) | android-app | :manager | 151 | 2 | 8 | 141 | 0 | 0 | 1.3% | 10.0 | PASS |
| [shizustore](https://github.com/timschneeb/ShizuStore) | android-app | :app | 259 | 44 | 13 | 201 | 1 | 0 | 17.4% | 31.0 | PASS |
| [signal](https://github.com/signalapp/Signal-Android) | jvm-lib | :core:util-jvm | 158 | 95 | 22 | 18 | 23 | 0 | 74.7% | 26.0 | PASS |
| [simplenote-android](https://github.com/Automattic/simplenote-android) | android-app | :Simplenote | 59 | 46 | 8 | 5 | 0 | 0 | 78.0% | 2.0 | PASS |
| [sketch](https://github.com/panpf/sketch) | jvm-lib | :sketch-core | 25 | 24 | 0 | 1 | 0 | 0 | 96.0% | 9.0 | PASS |
| [skip](https://github.com/GuoXiCheng/SKIP) | android-app | :app | 84 | 0 | 0 | 84 | 0 | 0 | 0.0% | 18.0 | PASS |
| [skyadb](https://github.com/sky22333/skyadb) | android-app | :app | 652 | 89 | 20 | 541 | 2 | 0 | 14.0% | 1.0 | PASS |
| [smart-autoclicker](https://github.com/Nain57/Smart-AutoClicker) | android-app | :smartautoclicker | 55 | 6 | 0 | 49 | 0 | 0 | 10.9% | 6.0 | PASS |
| [smartcookieweb](https://github.com/CookieJarApps/SmartCookieWeb) | android-app | :app | 643 | 6 | 2 | 635 | 0 | 0 | 0.9% | 0.0 | PASS |
| [smartisanmusic-revived](https://github.com/Mangi-11/SmartisanMusic-Revived) | android-app | :app | 1227 | 203 | 57 | 964 | 3 | 0 | 16.8% | 17.0 | PASS |
| [sms-ie](https://github.com/tmo1/sms-ie) | android-app | :app | 111 | 0 | 0 | 111 | 0 | 0 | 0.0% | 0.0 | PASS |
| [square](https://github.com/Lelonio/Square) | android-app | :app | 3966 | 106 | 44 | 3816 | 0 | 0 | 2.7% | 4.0 | PASS |
| [squircle-ce](https://github.com/massivemadness/Squircle-CE) | android-lib | :feature-explorer:impl | 337 | 98 | 30 | 200 | 9 | 0 | 31.8% | 6.0 | PASS |
| [stash](https://github.com/rawnaldclark/Stash) | android-lib | :core:data | 57 | 40 | 5 | 10 | 2 | 0 | 73.7% | 19.0 | PASS |
| [stickytimeline](https://github.com/sangcomz/StickyTimeLine) | android-lib | :stickytimelineview | 43 | 0 | 0 | 43 | 0 | 0 | 0.0% | 0.0 | PASS |
| [store](https://github.com/MobileNativeFoundation/Store) | jvm-lib | :store | 49 | 29 | 5 | 8 | 7 | 0 | 73.5% | 3.0 | PASS |
| [stream-chat](https://github.com/getstream/stream-chat-android) | jvm-lib | :stream-chat-android-core | 64 | 43 | 2 | 19 | 0 | 0 | 67.2% | 1.0 | PASS |
| [subtracks](https://github.com/austinried/subtracks) | android-app | :app | 42 | 31 | 5 | 6 | 0 | 0 | 73.8% | 11.0 | PASS |
| [supabase-kt](https://github.com/supabase/supabase-kt) | jvm-lib | :auth-kt | 64 | 33 | 14 | 15 | 2 | 0 | 54.7% | 4.0 | PASS |
| [supernova](https://github.com/tanujnotes/Supernova) | android-app | :app | 3950 | 698 | 159 | 3091 | 2 | 0 | 17.7% | 6.0 | PASS |
| [swiftslate](https://github.com/Musheer360/SwiftSlate) | android-app | :app | 280 | 86 | 7 | 186 | 1 | 0 | 31.1% | 2.0 | PASS |
| [tabulav3](https://github.com/Doryoku1223/TabulaV3) | android-app | :app | 1341 | 11 | 3 | 1327 | 0 | 0 | 0.8% | 1.0 | PASS |
| [tachiyomi-extensions](https://github.com/yuzono/tachiyomi-extensions) | android-lib | :core | 204 | 64 | 7 | 133 | 0 | 0 | 31.4% | 1.0 | PASS |
| [talkifytts](https://github.com/LonePheasantWarrior/TalkifyTTS) | android-app | :app | 1193 | 397 | 112 | 677 | 7 | 0 | 33.9% | 3.0 | PASS |
| [tarnhelm](https://github.com/lz233/Tarnhelm) | android-app | :app | 117 | 0 | 0 | 117 | 0 | 0 | 0.0% | 0.0 | PASS |
| [tasks](https://github.com/tasks/tasks) | android-app | :app | 264 | 71 | 31 | 160 | 2 | 0 | 27.7% | 5.0 | PASS |
| [thunderbird](https://github.com/thunderbird/thunderbird-android) | android-lib | :legacy:core | 366 | 301 | 44 | 21 | 0 | 0 | 82.2% | 7.0 | PASS |
| [tigris](https://github.com/lesnolie/Tigris) | android-app | :app | 1781 | 226 | 98 | 1457 | 0 | 0 | 12.7% | 1.0 | PASS |
| [timer-machine-android](https://github.com/timer-machine/timer-machine-android) | android-lib | :domain | 61 | 25 | 2 | 34 | 0 | 0 | 41.0% | 28.0 | PASS |
| [todometer-kmp](https://github.com/serbelga/Todometer-KMP) | jvm-lib | :common:database | 2 | 0 | 0 | 2 | 0 | 0 | 0.0% | 1.0 | PASS |
| [tomato](https://github.com/nsh07/Tomato) | jvm-lib | :shared | 499 | 25 | 17 | 447 | 0 | 10 | 5.1% | 7.0 | PASS |
| [toolneuron](https://github.com/Siddhesh2377/ToolNeuron) | android-app | :app | 385 | 1 | 0 | 384 | 0 | 0 | 0.3% | 1.0 | PASS |
| [trackr](https://github.com/5151561/Trackr) | android | :androidApp | 186 | 88 | 46 | 51 | 1 | 0 | 47.8% | 42.0 | PASS |
| [traffic-light](https://github.com/leekleak/traffic-light) | android-app | :app | 45 | 9 | 7 | 29 | 0 | 0 | 20.0% | 2.0 | PASS |
| [transfer](https://github.com/matan-h/Transfer) | android-app | :app | 7 | 0 | 0 | 7 | 0 | 0 | 0.0% | 0.0 | PASS |
| [transportr](https://github.com/grote/Transportr) | android-app | :app | 299 | 13 | 3 | 283 | 0 | 0 | 4.3% | 1.0 | PASS |
| [triliumdroid](https://github.com/FliegendeWurst/TriliumDroid) | android-app | :app | 384 | 4 | 0 | 380 | 0 | 0 | 1.0% | 0.0 | PASS |
| [trove](https://github.com/BeiChen-CN/Trove) | jvm-lib | :domain | 94 | 52 | 2 | 40 | 0 | 0 | 55.3% | 1.0 | PASS |
| [tv-bro](https://github.com/truefedex/tv-bro) | android-lib | :adblock | 1632 | 1147 | 229 | 239 | 17 | 0 | 71.3% | 6.0 | PASS |
| [twine](https://github.com/msasikanth/twine) | jvm-lib | :shared | 4935 | 481 | 258 | 4187 | 9 | 0 | 9.9% | 9.0 | PASS |
| [tyr](https://github.com/JB-SelfCompany/Tyr) | android-app | :app | 376 | 24 | 15 | 337 | 0 | 0 | 6.4% | 1.0 | PASS |
| [tyranor-next](https://github.com/SIRENA-Core/Tyranor-Next) | android-app | :app | 331 | 163 | 18 | 144 | 6 | 0 | 51.1% | 11.0 | PASS |
| [uhabits](https://github.com/iSoron/uhabits) | jvm-lib | :uhabits-core | 1174 | 631 | 245 | 296 | 1 | 1 | 53.9% | 5.0 | PASS |
| [universal-installer](https://github.com/pass-with-high-score/universal-installer) | jvm-lib | :core | 1652 | 196 | 113 | 1343 | 0 | 0 | 11.9% | 2.0 | PASS |
| [upgradeall](https://github.com/DUpdateSystem/UpgradeAll) | android-lib | :core-utils | 259 | 0 | 0 | 259 | 0 | 0 | 0.0% | 0.0 | PASS |
| [vesti](https://github.com/bubelov/vesti) | jvm-lib | :shared | 134 | 101 | 9 | 21 | 3 | 0 | 77.6% | 2.0 | PASS |
| [vflow](https://github.com/ChaoMixian/vFlow) | android-app | :app | 16031 | 1411 | 374 | 14244 | 2 | 0 | 8.8% | 6.0 | PASS |
| [visual-code-space](https://github.com/Visual-Code-Space/Visual-Code-Space) | android-lib | :feature:plugins | 5 | 0 | 0 | 5 | 0 | 0 | 0.0% | 22.0 | PASS |
| [vk-turn-proxy-android](https://github.com/MYSOREZ/vk-turn-proxy-android) | android-app | :app | 106 | 0 | 0 | 106 | 0 | 0 | 0.0% | 1.0 | PASS |
| [voice](https://github.com/PaulWoitaschek/Voice) | android-lib | :core:scanner | 116 | 95 | 8 | 10 | 3 | 0 | 84.5% | 8.0 | PASS |
| [vpnhotspot](https://github.com/Mygod/VPNHotspot) | android-app | :mobile | 682 | 25 | 1 | 656 | 0 | 0 | 3.7% | 2.0 | PASS |
| [vyxel-apps](https://github.com/NikhilKain/vyxel-apps) | android-app | :app | 1020 | 51 | 23 | 946 | 0 | 0 | 5.0% | 2.0 | PASS |
| [waenhancer](https://github.com/Waenhancer-Dev/WaEnhancer) | android-app | :app | 6979 | 13 | 0 | 6966 | 0 | 0 | 0.2% | 2.0 | PASS |
| [wallet-android](https://github.com/mycelium-com/wallet-android) | jvm-lib | :walletcore | 735 | 153 | 81 | 501 | 0 | 0 | 20.8% | 3.0 | PASS |
| [watomatic](https://github.com/adeekshith/watomatic) | android-app | :app | 234 | 65 | 15 | 154 | 0 | 0 | 27.8% | 4.0 | PASS |
| [weathermaster](https://github.com/PranshulGG/WeatherMaster) | android-app | :app | 994 | 0 | 0 | 994 | 0 | 0 | 0.0% | 3.0 | PASS |
| [wecompose](https://github.com/rengwuxian/WeCompose) | android-app | :app | 16 | 0 | 0 | 16 | 0 | 0 | 0.0% | 1.0 | PASS |
| [wheelview](https://github.com/venshine/WheelView) | android-lib | :wheelview | 50 | 22 | 16 | 11 | 1 | 0 | 46.0% | 4.0 | PASS |
| [whitevpn](https://github.com/WhiteDNS/WhiteVPN) | android-app | :app | 1554 | 515 | 89 | 948 | 2 | 0 | 33.3% | 5.0 | PASS |
| [wifi-password-manager](https://github.com/Khh-vu/wifi-password-manager) | android-app | :app | 175 | 0 | 0 | 175 | 0 | 0 | 0.0% | 1.0 | PASS |
| [wifianalyzer](https://github.com/VREMSoftwareDevelopment/WiFiAnalyzer) | android-app | :app | 26 | 24 | 1 | 1 | 0 | 0 | 92.3% | 8.0 | PASS |
| [wikipedia](https://github.com/wikimedia/apps-android-wikipedia) | android-lib | :analytics:testkitchen | 174 | 98 | 13 | 63 | 0 | 0 | 56.3% | 0.0 | PASS |
| [windowslauncher](https://github.com/jovanovski/windowslauncher) | android-app | :app | 3243 | 85 | 22 | 3133 | 3 | 0 | 2.7% | 2.0 | PASS |
| [wordpress-fluxc](https://github.com/wordpress-mobile/WordPress-Android) | android-lib | :libs:fluxc | 206 | 120 | 10 | 76 | 0 | 0 | 58.3% | 8.0 | PASS |
| [workflow-kotlin](https://github.com/square/workflow-kotlin) | jvm-lib | :workflow-testing | 235 | 161 | 21 | 45 | 8 | 0 | 71.9% | 6.0 | PASS |
| [xcertplay](https://github.com/shilapi/xcertplay) | jvm-lib | :shared | 1065 | 400 | 58 | 607 | 0 | 0 | 37.6% | 7.0 | PASS |
| [xgesture](https://github.com/qpst4/XGesture) | android-lib | :core:notification | 139 | 42 | 9 | 88 | 0 | 0 | 30.2% | 1.0 | PASS |
| [xiaomihelper](https://github.com/HowieHChen/XiaomiHelper) | android-app | :app | 1305 | 36 | 2 | 1267 | 0 | 0 | 2.8% | 1.0 | PASS |
| [xmlclassguard](https://github.com/liujingxing/XmlClassGuard) | gradle-plugin | :plugin | 91 | 3 | 1 | 86 | 1 | 0 | 4.4% | 1.0 | PASS |
| [xmlutil](https://github.com/pdvrieze/xmlutil) | jvm-lib | :serialization | 335 | 150 | 48 | 136 | 1 | 0 | 45.1% | 9.0 | PASS |
| [xposedfakelocation](https://github.com/noobexon1/XposedFakeLocation) | android-app | :app | 716 | 240 | 44 | 430 | 2 | 0 | 33.8% | 3.0 | PASS |
| [xtmapper](https://github.com/Xtr126/XtMapper) | android-app | :app | 825 | 279 | 72 | 473 | 1 | 0 | 33.9% | 8.0 | PASS |
| [yagnilauncher](https://github.com/T31n/YagniLauncher) | jvm-lib | :domain:use-case | 129 | 22 | 10 | 97 | 0 | 0 | 17.1% | 2.0 | PASS |
| [yetcalc](https://github.com/Yet-Zio/yetCalc) | android-app | :app | 443 | 0 | 0 | 443 | 0 | 0 | 0.0% | 0.0 | PASS |
| [yokai](https://github.com/null2264/yokai) | android-app | :app | 11731 | 7 | 0 | 11724 | 0 | 0 | 0.1% | 5.0 | PASS |
| [youtube-clone-kmp](https://github.com/KhubaibKhan4/Youtube-Clone-KMP) | jvm-lib | :composeApp | 173 | 1 | 2 | 170 | 0 | 0 | 0.6% | 3.0 | PASS |
| [youtubedl-android](https://github.com/yausername/youtubedl-android) | android-lib | :library | 89 | 0 | 0 | 89 | 0 | 0 | 0.0% | 1.0 | PASS |
| [yunget](https://github.com/jiayuxuan123/YunGet) | jvm-lib | :core | 1038 | 112 | 20 | 906 | 0 | 0 | 10.8% | 1.0 | PASS |
| [yunx](https://github.com/CYQawa/YunX) | android-app | :app | 2321 | 75 | 10 | 2236 | 0 | 0 | 3.2% | 2.0 | PASS |
| [zenith](https://github.com/1372Slash/Zenith) | android-app | :app | 4822 | 56 | 26 | 4740 | 0 | 0 | 1.2% | 6.0 | PASS |
| [zotero-android](https://github.com/zotero/zotero-android) | android-app | :app | 2299 | 34 | 19 | 2246 | 0 | 0 | 1.5% | 5.0 | PASS |
| [zxinglite](https://github.com/jenly1314/ZXingLite) | android-lib | :zxing-lite | 140 | 0 | 0 | 140 | 0 | 0 | 0.0% | 0.0 | PASS |

### Ran but stopped before a report

Failures by class:

| Class | Runs | Share |
|---|---|---|
| Build failed, other | 105 | 47.5% |
| Baseline red, the project's tests fail on the original classes | 56 | 25.3% |
| Outer time limit of the runner | 31 | 14.0% |
| Android Gradle plugin below 8.4 refused | 23 | 10.4% |
| MutKt generated no mutant in the module | 2 | 0.9% |
| Run finished, the harness found no report file at the path it reads | 2 | 0.9% |
| The module has no test classes, nothing to analyse | 1 | 0.5% |
| Git checkout or network failed | 1 | 0.5% |

A run that stopped before a report is put in a class from its own log; the table lists each repo with its class. 221 runs stopped.

- Build failed, other (105): a project build that fails before or around MutKt. Typical causes in the logs are Kotlin or Java compile errors, a native toolchain the machine lacks (cargo, go, rustup), a local properties, signing or `google-services.json` file the repo does not ship, dependencies that cannot be resolved, Gradle 6 or 7 builds that the harness's init script cannot load, and a few MutKt configuration errors: an `engines` entry with no engine on the classpath, a test task on Java 11, an Android plugin MutKt cannot see (apply MutKt in the same `plugins { }` block), a Kotlin Multiplatform build with no JVM target.
- Baseline red (54): the project's own tests fail on the original classes. mollyim-android and opendroid fail on a native library (`UnsatisfiedLinkError`); playtranslate, thor and open-headunit run out of heap in Robolectric tests (MUTKT-496); etchdroid uses the JUnit 5 Robolectric extension, which is unsupported (MUTKT-483).
- Outer time limit (31): the run passed the 2700 s limit of the runner. 22 of them had a report in the earlier full run of this corpus. Some were caused by the Mac sleeping or being overloaded during the run; they were not re-run and are not evidence of a MutKt hang.
- Android Gradle plugin below 8.4 (22): MutKt refuses the build by design (supported: AGP 8.4 through 9.x). A Gradle below 8.11 only logs a warning and runs.
- Git checkout or network failed (4): the repo itself could not be fetched, so MutKt never ran.
- whatif: MutKt generated no mutant in the module
- activitylauncher: MutKt generated no mutant in the module
- android-drive: The module has no test classes, nothing to analyse
- c001apk: Run finished, the harness found no report file at the path it reads
- yuehong-privilege-assistant: Run finished, the harness found no report file at the path it reads

Each run:

| Repo | Type | Cause |
|---|---|---|
| anyapk | android-app | Android Gradle plugin below 8.4 refused |
| maestro | jvm-lib | Build failed, other |
| quick-tile-settings | android-app | Outer time limit of the runner |
| readium | android-lib | Outer time limit of the runner |
| roborazzi | android-lib | Outer time limit of the runner |
| smolchat-android | android-app | Outer time limit of the runner |
| snaptick | android-app | Outer time limit of the runner |
| spotui | android-app | Outer time limit of the runner |
| stripe | android-lib | Outer time limit of the runner |
| telemetrycleaner | android-app | Outer time limit of the runner |
| turbo-android | android-lib | Android Gradle plugin below 8.4 refused |
| urik | android-app | Outer time limit of the runner |
| seeneva-reader-android | jvm-lib | Android Gradle plugin below 8.4 refused |
| and-bible | android-app | Baseline red, the project's tests fail on the original classes |
| android-cleanarchitecture-kotlin | android-app | Build failed, other |
| clustertune | android-app | Baseline red, the project's tests fail on the original classes |
| cyime | android-lib | Baseline red, the project's tests fail on the original classes |
| flowtextview | android-lib | Build failed, other |
| grayjay-android | android-app | Build failed, other |
| kizzy | jvm-lib | Baseline red, the project's tests fail on the original classes |
| playtranslate | android-app | Baseline red, the project's tests fail on the original classes |
| rknhardering | android-app | Baseline red, the project's tests fail on the original classes |
| spotube | android-app | Build failed, other |
| stockticker | android-app | Build failed, other |
| telegram-sms | android-app | Baseline red, the project's tests fail on the original classes |
| trail-sense | android-app | Baseline red, the project's tests fail on the original classes |
| 8vim | jvm-lib | Build failed, other |
| aaidrive | android-app | Build failed, other |
| adclose | android-app | Build failed, other |
| android-custom-lint-rules | jvm-lib | Build failed, other |
| android-diia | android-lib | Baseline red, the project's tests fail on the original classes |
| android-ip-camera | android-app | Build failed, other |
| anytype-kotlin | jvm-lib | Build failed, other |
| apkclaw | android-app | Build failed, other |
| archivetune | android-app | Build failed, other |
| audiofy | android-lib | Build failed, other |
| bilipai | android-app | Outer time limit of the runner |
| boundo | android-app | Baseline red, the project's tests fail on the original classes |
| ciallo-reader | android-app | Build failed, other |
| collect | android-app | Baseline red, the project's tests fail on the original classes |
| cometchat-uikit-android | android-lib | Build failed, other |
| curbox-android | android-app | Baseline red, the project's tests fail on the original classes |
| dshbox | android-app | Baseline red, the project's tests fail on the original classes |
| emojiface | android-app | Build failed, other |
| eta | android-app | Outer time limit of the runner |
| extended-spans | android-lib | Baseline red, the project's tests fail on the original classes |
| fairscan | jvm-lib | Build failed, other |
| android-upload-service | android-lib | Android Gradle plugin below 8.4 refused |
| bili-down-out | android-app | Android Gradle plugin below 8.4 refused |
| equalizer314 | android-app | Android Gradle plugin below 8.4 refused |
| lottie | android-lib | Android Gradle plugin below 8.4 refused |
| mollyim-android | jvm-lib | Baseline red, the project's tests fail on the original classes |
| nekome | android-app | Android Gradle plugin below 8.4 refused |
| opencalc | android-app | Baseline red, the project's tests fail on the original classes |
| opendroid | android-app | Baseline red, the project's tests fail on the original classes |
| permission-pilot | android-app | Outer time limit of the runner |
| pixiv-shaft | android-lib | Outer time limit of the runner |
| porter | android-lib | Outer time limit of the runner |
| privacysentry | android-lib | Android Gradle plugin below 8.4 refused |
| revenuecat | android-lib | Outer time limit of the runner |
| sentry-java | jvm-lib | Outer time limit of the runner |
| shizuwall | android-app | Outer time limit of the runner |
| simplehook | android-app | Build failed, other |
| simplestorage | android-lib | Outer time limit of the runner |
| smartisland | android-app | Outer time limit of the runner |
| spacex-prepare-for-clean-architecture-liftoff | android-lib | Outer time limit of the runner |
| stream-video-android | android-lib | Outer time limit of the runner |
| superlyric | jvm-lib | Outer time limit of the runner |
| whatif | android-lib | MutKt generated no mutant in the module |
| whitedns-android | android-app | Baseline red, the project's tests fail on the original classes |
| agnentic-voice-ai-sdk | android-lib | Build failed, other |
| animius | android-app | Baseline red, the project's tests fail on the original classes |
| breezy-weather | android-lib | Baseline red, the project's tests fail on the original classes |
| episteme | android-app | Baseline red, the project's tests fail on the original classes |
| etchdroid | android-app | Baseline red, the project's tests fail on the original classes |
| habitica-android | android-app | Build failed, other |
| kamera | android-lib | Baseline red, the project's tests fail on the original classes |
| laqoo | android-app | Baseline red, the project's tests fail on the original classes |
| maa-meow | android-app | Build failed, other |
| shevery | android-app | Build failed, other |
| traccar-client-android | android-app | Build failed, other |
| universal-patch-manager | android-app | Build failed, other |
| xime | android-lib | Baseline red, the project's tests fail on the original classes |
| zapstore | android-lib | Build failed, other |
| aaf-easydiary | android-app | Baseline red, the project's tests fail on the original classes |
| activitylauncher | android-app | MutKt generated no mutant in the module |
| aicode | android-app | Baseline red, the project's tests fail on the original classes |
| amaze | android-app | Baseline red, the project's tests fail on the original classes |
| android-auto-api | android-app | Build failed, other |
| android-customtabs | android-lib | Build failed, other |
| android-drive | android-lib | The module has no test classes, nothing to analyse |
| android-lumo | android-app | Build failed, other |
| antigem | jvm | Build failed, other |
| apk-extractor | android-app | Build failed, other |
| arasclient | android-app | Build failed, other |
| arvio | android-app | Baseline red, the project's tests fail on the original classes |
| bibi-keyboard | android-app | Build failed, other |
| blurr | android-app | Build failed, other |
| bugsnag-android | android-lib | Build failed, other |
| c001apk | android-app | Run finished, the harness found no report file at the path it reads |
| canaree-music-player | android-lib | Build failed, other |
| circletosearch | android-app | Build failed, other |
| client | android-app | Baseline red, the project's tests fail on the original classes |
| columba | android-app | Outer time limit of the runner |
| compass | android-app | Build failed, other |
| confetti | android-app | Baseline red, the project's tests fail on the original classes |
| dsh-mobile | android-app | Build failed, other |
| exif-eraser | android-app | Build failed, other |
| extendroid | android-app | Build failed, other |
| feed-flow | jvm-lib | Outer time limit of the runner |
| twiderex-android | jvm-lib | Build failed, other |
| shot | android-lib | Android Gradle plugin below 8.4 refused |
| scarlet | jvm-lib | Build failed, other |
| red-moon | android-lib | Build failed, other |
| reactive-mvvm-android | android-app | Build failed, other |
| ownboxforandroid | android-app | Build failed, other |
| openfoodfacts-androidapp | android-app | Android Gradle plugin below 8.4 refused |
| nrfr | android-app | Build failed, other |
| multiapp | android-app | Build failed, other |
| longan | android-lib | Build failed, other |
| lampa | android-app | Android Gradle plugin below 8.4 refused |
| kotlin-coroutines-and-flow-usecases-on-android | android-app | Baseline red, the project's tests fail on the original classes |
| instant-weather | android-app | Build failed, other |
| grabredenvelope | android-app | Android Gradle plugin below 8.4 refused |
| fastadapter | android-lib | Android Gradle plugin below 8.4 refused |
| facebook-android-sdk | android-lib | Android Gradle plugin below 8.4 refused |
| droiddeck | android-app | Build failed, other |
| compose-cropper | android-lib | Android Gradle plugin below 8.4 refused |
| atlantis-android | android-lib | Baseline red, the project's tests fail on the original classes |
| appupdate | android-lib | Build failed, other |
| android-sms-gateway | android-app | Android Gradle plugin below 8.4 refused |
| zoo-for-zotero | android-app | Build failed, other |
| zalithlauncher2 | android-app | Build failed, other |
| yuehong-privilege-assistant | jvm-lib | Run finished, the harness found no report file at the path it reads |
| wholphin | android-app | Build failed, other |
| waenhancerx | android-app | Build failed, other |
| vivi-music | android-lib | Baseline red, the project's tests fail on the original classes |
| vela | android-lib | Build failed, other |
| ultimate-file-manager-pro | android-app | Baseline red, the project's tests fail on the original classes |
| throneforandroid | android-app | Build failed, other |
| thor | android-app | Baseline red, the project's tests fail on the original classes |
| tessera-linux | android-app | Build failed, other |
| tack-android | android-lib | Build failed, other |
| streetcomplete | android-app | Build failed, other |
| smartscan-android | android-lib | Build failed, other |
| showcaseapp | jvm-lib | Build failed, other |
| shizzi | android-app | Build failed, other |
| sdai-kmp | android-lib | Build failed, other |
| riplay | jvm-lib | Build failed, other |
| revanced-patcher | jvm-lib | Build failed, other |
| qralarm-android | android-app | Build failed, other |
| proxy-turn-vk-android | android-app | Build failed, other |
| prism | android-app | Outer time limit of the runner |
| pixelplayer | android-app | Baseline red, the project's tests fail on the original classes |
| photoncamera | android-app | Build failed, other |
| phocid | android-app | Build failed, other |
| palmclaw | android-app | Baseline red, the project's tests fail on the original classes |
| os-updater | android-app | Build failed, other |
| open-headunit | android-app | Baseline red, the project's tests fail on the original classes |
| olcng | android-app | Build failed, other |
| nightzuku | android-app | Build failed, other |
| nexalloy | android-app | Baseline red, the project's tests fail on the original classes |
| netfixmobile | android-app | Build failed, other |
| mytvb | android-app | Baseline red, the project's tests fail on the original classes |
| myexpenses | android-app | Baseline red, the project's tests fail on the original classes |
| mockk | jvm-lib | Baseline red, the project's tests fail on the original classes |
| mobileclaw | android-app | Build failed, other |
| metrodroid | android-app | Baseline red, the project's tests fail on the original classes |
| memory-game | android-app | Build failed, other |
| mauth | android-app | Build failed, other |
| magellan | android-lib | Build failed, other |
| lumi_books | android-app | Outer time limit of the runner |
| lsprivilege | android-app | Baseline red, the project's tests fail on the original classes |
| logcatreader | android-lib | Baseline red, the project's tests fail on the original classes |
| kunbox | android-app | Build failed, other |
| kotlin-modular-tdd-coroutines-mvvm | jvm-lib | Build failed, other |
| kickstarter | android-app | Baseline red, the project's tests fail on the original classes |
| kamel | jvm-lib | Outer time limit of the runner |
| kable | jvm-lib | Outer time limit of the runner |
| why-not-compose | android-app | Build failed, other |
| wasted | android-app | Android Gradle plugin below 8.4 refused |
| tvflix | android-app | Build failed, other |
| shinebutton | android-lib | Android Gradle plugin below 8.4 refused |
| retroauth | jvm-lib | Build failed, other |
| recycler-view-divider | android-lib | Build failed, other |
| passandroid | android-app | Build failed, other |
| overlay-translator | android-app | Baseline red, the project's tests fail on the original classes |
| open-video-editor | android-app | Build failed, other |
| mirrly-tg-proxy | jvm-lib | Build failed, other |
| libaums | android-lib | Build failed, other |
| kpermissions | android-lib | Build failed, other |
| kaspresso | android-lib | Build failed, other |
| hoa | android-app | Android Gradle plugin below 8.4 refused |
| flippable | android-lib | Android Gradle plugin below 8.4 refused |
| fancyshowcaseview | android-lib | Android Gradle plugin below 8.4 refused |
| extinguish | android-app | Build failed, other |
| composecalendar | android-lib | Android Gradle plugin below 8.4 refused |
| cleverkeys | android-app | Outer time limit of the runner |
| bannerlator | android-app | Baseline red, the project's tests fail on the original classes |
| antimine-android | android-lib | Build failed, other |
| and-code | android-app | Build failed, other |
| zoomimage | jvm-lib | Baseline red, the project's tests fail on the original classes |
| yukihook | android-lib | Build failed, other |
| xhs_downloader_android | android-app | Build failed, other |
| web-to-app | android-app | Baseline red, the project's tests fail on the original classes |
| void-for-jellyfin | android-app | Build failed, other |
| unstoppable-wallet-android | android-lib | Baseline red, the project's tests fail on the original classes |
| tv-maniac | android-lib | Build failed, other |
| timeplanner | android-lib | Build failed, other |
| threema-android | jvm-lib | Build failed, other |
| tetherfusenet | android-lib | Build failed, other |
| taosheng | android-app | Baseline red, the project's tests fail on the original classes |
| subcase | android-app | Build failed, other |
| slaytheamethystmodded | android-app | Baseline red, the project's tests fail on the original classes |
| showkase | jvm-lib | Baseline red, the project's tests fail on the original classes |
| show-java | android-app | Baseline red, the project's tests fail on the original classes |
| sensorserver | android-lib | Build failed, other |
| rhythm | android-app | Outer time limit of the runner |
| reveriepaint | android-app | Git checkout or network failed |
| rethink-app | android-app | Outer time limit of the runner |
| recompa | jvm-lib | Build failed, other |

### Skipped

| Repo | Type | Reason |
|---|---|---|

## Aggregates

- Repos with a report: 421; mutants: 361459; Killed 43762, Survived 12025, NoCoverage 305201, Timeout 452, RuntimeError 19
- Score over all mutants: 12.2%
- Per-repo score: median 21.4%, mean 29.9%
- Wall time per repo (minutes, build included): median 3.0, mean 4.8
- NO_COVERAGE share of all mutants: 84.4%

Survivors by operator:

| Operator | Mutants | Survived | Survival rate | Share of survivors |
|---|---|---|---|---|
| negate-conditionals | 196677 | 3873 | 2.0% | 32.2% |
| arithmetic | 53964 | 3557 | 6.6% | 29.6% |
| conditionals-boundary | 28429 | 3113 | 11.0% | 25.9% |
| null-returns | 31232 | 411 | 1.3% | 3.4% |
| true-returns | 14842 | 390 | 2.6% | 3.2% |
| empty-returns | 11197 | 242 | 2.2% | 2.0% |
| false-returns | 13978 | 228 | 1.6% | 1.9% |
| return-vals | 11140 | 211 | 1.9% | 1.8% |

### Generated-code noise

0.7.0 keeps the generated-code filters of 0.6.1 and adds the log-only code filter and the count of skipped sites in the summary. The filters and skip rules are listed in [operators.md](operators.md#noise-filters); user-written code in generated-looking classes is still mutated.

What the reports show:

- The NO_COVERAGE share of all mutants is in the aggregates above: code that no test of the module reaches, not generated code. It is far above the 35.5% of the 0.6.1 page because many repos here are app modules with few tests: the median repo has 70% NO_COVERAGE, and 10 repos hold 41% of all NO_COVERAGE mutants.
- 93 mutants (0.03% of all) sit on line 1 of their file, in 15 repos: the signature of line-less generated code.
- None sit in `$$serializer` classes, 3 in a `$Creator` class (2 repos), 562 in `DefaultImpls` classes (64 repos) and 3,464 in `$$inlined` classes (180 repos). The filters keep the lambdas a caller passes and the bodies of interface default methods, which are user code, so the last two counts are an upper bound of the noise.

## What the run found

0.7.0 compared with the earlier full run of the same corpus (a development build of 12 December, after 0.6.1), on the 391 repos that have a report in both:

- No repo that ran before lost its report to a MutKt error: the 23 that have none now stopped at the 2700 s limit (22, not re-run, so a cause in MutKt is not ruled out; MUTKT-494 records a slowdown on one repo) or on a failed git fetch (1).
- Of the 327,097 mutants present in both reports, 137 changed status. ERROR became a result for 48 (38 killed, 8 survived, 2 timeout) and a result became ERROR for 15; 23 went from killed to survived and 13 from survived to killed; the rest moved between killed and timeout (28) or between survived and no coverage (10).
- ERROR mutants fell from 54 to 19 over those repos (33 of the 35 on mutants present in both reports, the other 2 on mutants present in only one). labs-archiveassistant went from 39 ERROR to 0 (32 killed, 7 survived) after the child JVM and out-of-memory fixes. The ERRORs that rose are by design: a mutant that runs the test JVM out of memory is ERROR (uhabits, deepseek-harness-mobile), and a kill that also fails on the original classes when run alone is not trusted (tomato, 10).
- 49 repos' scores moved by a point or more and 10 by five points or more. Nine of those 10 were cut off by the 6-minute budget at a different number of mutants; the tenth, tyranor-next, has 44 more mutants than before, which was not investigated.
- Repos at 0% with no test attributed (bcr, coffee, apkupdater, peristyle, greenstash) had the same 0% in the earlier run: their tests never call the analysed classes. 59 repos have no killed or timed-out mutant.

Issues the run found in MutKt, one line each with its MUTKT-n:

### False results

- MUTKT-331: a kill from a test JVM that still held an earlier run is rerun on a fresh JVM.
- MUTKT-371: every baseline starts in a fresh test JVM, so a test that passes once per JVM no longer fails the task.
- MUTKT-465: a test class that gets `@TestInstance(PER_CLASS)` or `@TestMethodOrder` from an interface or a meta-annotation had its methods run one at a time, which could report a false kill.
- MUTKT-488: a mutant that ends the test JVM with an `OutOfMemoryError` is ERROR, not a kill.
- MUTKT-468, MUTKT-470 and MUTKT-474: status hazards closed, the time budget held in reruns and confirmations, child `System.out` and `System.err` made `PrintStream` subclasses.

### Noise

- MUTKT-340: compiler-generated code that is not the project's (property accessors, serialization annotation classes, `DefaultImpls` forwarders, suspend plumbing) is not mutated.
- MUTKT-349: copied bodies of `@InlineOnly` standard library functions are not mutated; MUTKT-366 and MUTKT-367 keep the user mutants the filters dropped.
- MUTKT-319: the `@JvmStatic` forwarder of a companion member is skipped.
- MUTKT-321, MUTKT-429 and MUTKT-448: guards of a logging facade, log guards read through a private-property accessor, and ordinals of log-only sites.
- MUTKT-495: `null-safety` no longer removes the null checks the compiler inserts.

### Build failures

- MUTKT-467: a class ASM cannot read is skipped with a warning instead of ending the run.
- MUTKT-471: the temporary directory of the test JVMs is shorter, for the unix socket path limit on macOS.
- MUTKT-472: a class without tests whose methods name a type that cannot be loaded no longer fails a JUnit 4 baseline.
- MUTKT-478 and MUTKT-482: a project's own JUnit Platform commons is kept when it is newer than MutKt's, with and without a launcher.
- MUTKT-466: a result history that cannot be written is a warning, not a lost report.
- MUTKT-364: a Kotlin Multiplatform module gets one `mutkt` task on its JVM target.
- MUTKT-365: SMAP lines of `-1` are accepted as unknown.
- MUTKT-370 and MUTKT-373: the project's kotlin-reflect reaches the test JVM, and tests with `#` in their name run with their class.
- MUTKT-475, MUTKT-476 and MUTKT-481: the unsupported-AGP and old-Gradle messages name the required versions, the Android plugin error says how to apply MutKt, and a Gradle below 8.11 warns instead of failing.

### Report usefulness

- MUTKT-343: reports say which MutKt run made them, and classes whose mutants were all sampled out are not listed as unmutated.
- MUTKT-477: a run in which no test reached any mutant warns instead of ending as a quiet 0%.
- MUTKT-473: the Test task's JUnit Platform tags apply to the mutant runs too.
- MUTKT-486: tests of an aborted run still count as covering.
- MUTKT-382, MUTKT-490 and MUTKT-491: survivors in the copies of a project inline function are grouped by site, and partial-score reports say so.

### Still open

- MUTKT-494: strikt runs about twice as slow as with 0.6.1 (performance, planned for 0.8.0).
- MUTKT-495: the noise gaps the PITest comparison found ([vs-pitest.md](vs-pitest.md)); `null-safety` compiler checks are fixed, the rest is open.
- MUTKT-496: Robolectric tests that run out of heap stop the baseline (playtranslate, thor, open-headunit); planned after 0.7.0.
- MUTKT-497: survivors of the standard library's `Int.mod` in mihon.
- MUTKT-483: the JUnit 5 Robolectric extension is documented as unsupported (etchdroid).

## Examples of test gaps

Survivors in public code, each with the test that would kill it. They come from the reports of this run, read against the project's tests; none of these is a MutKt defect.

- sandwich, `RetryAfterExtensions.kt` line 46 (`takeIf { it >= 0 }` on the `Retry-After` header): `conditionals-boundary` survives. No test sends `Retry-After: 0`. A test with that header that expects a delay of 0 kills it.
- pachli, `LenientRfc3339DateJsonAdapter.kt` line 253 (`seconds in 60..62`, the leap-second clamp): the upper-bound `conditionals-boundary` survives and the lower-bound ones are NO_COVERAGE. No test parses a leap second. A timestamp with seconds `60` and one with `62` kill them.
- okta-idx, `IdxRemediation.kt` lines 230 and 233 (`computeHasVisibleFields` through a form and through options): `true-returns` and `false-returns` survive on both. No test asserts `hasVisibleFields` for a remediation whose only visible field is inside its form or its options. One test with a visible field there, and one with none, kill all four.

## Limits

- Kotlin Multiplatform projects are mutated on their JVM target only; native, JS and wasm targets are not supported ([kmp.md](kmp.md)).
- MutKt mutates the module it runs on, so tests that live in another module do not reach it.
- Tests that run the code in a separate Gradle build (TestKit) do not cover it: its mutants are NO_COVERAGE.
- Mutant JVMs run side by side on one machine, so tests that write fixed paths under `/tmp` or bind fixed ports can interfere with each other.
- Tests that need a native library the host does not have (a JNI or JNA library built for Android) fail on the original classes, so the run stops before a report.
- Screenshot tests gated by a Roborazzi property exercise the code only when it is set, so the mutants behind them are NO_COVERAGE.
- A suite whose baseline takes minutes can pass the outer 2700 s limit of the runner and stop without a report.
- The mutation phase was cut off after 6 minutes per repo, so a repo's score covers the mutants that ran in that time, and the same repo can score differently between runs.
- The score depends on `targetClasses`: every repo here is a slice of one module, so scores compare tests of that slice, not whole projects.
- A test that scans the system class loader (Guava's `ClassPath.from(ClassLoader.getSystemClassLoader())`) or redefines project classes through it (Byte Buddy's agent) fails in the baseline; leave it out with `excludeTests` ([faq](faq.md)). No repo of this run exercised it.
- Tests that use the JUnit 5 Robolectric extension (`tech.apter.junit.jupiter.robolectric`) fail in the baseline (etchdroid; [faq](faq.md)).
- Getters of constructor defaults (`val excludes = listOf()`) survive, since no test sets a non-default value; use a non-default value in a test or `@SuppressMutations`.

## Reproduction

The corpus file (with the commit of each repo) and the run log are not published; the per-repo numbers are in the results table. `tools/e2e/run.sh --corpus <corpus.json> <name>` runs one repo from a corpus file in the format of `tools/e2e/corpus.json`, and the tables above come from `tools/e2e/benchmark_report.py` (see `tools/e2e/README.md`).
