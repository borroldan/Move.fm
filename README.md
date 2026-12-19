# Move.fm

Android alkalmazás, amely a felhasználó Spotify-os hallgatási előzményeit követi, műfaji statisztikákat készít belőlük, és ajánlásokkal segít bővíteni a zenei ízlést. Szakdolgozati projekt (SZTE Informatikai Intézet, programtervező informatikus BSc).

## Jelenlegi állapot

| Funkció | Állapot |
|---|---|
| Regisztráció, bejelentkezés, kijelentkezés (Firebase Authentication) | kész |
| Profil, világos és sötét téma | kész |
| Spotify-fiók összekapcsolása (PKCE, kliens titok nélkül) | kész, valódi fiókkal tesztelve |
| A kapcsolat a Move.fm-fiókhoz kötődik, más készüléken is megmarad | kész, valódi fiókkal tesztelve |
| Spotify-fiók leválasztása a profil képernyőn | kész, valódi fiókkal tesztelve |
| A tokenek titkosított tárolása a készüléken (Android Keystore, AES-GCM) | kész |
| Hozzáférési token megújítása (a lecserélt frissítő token szinkronizálásával) | kész, egységtesztelve |
| Hallgatási előzmények gyűjtése a háttérben és az Előzmények képernyő | kész, valódi fiókkal részben tesztelve |
| A szinkronizálás gyakorisága a beállításokban (5 / 15 / 30 / 60 perc, alapértelmezés 30) | kész, próba folyamatban |
| Korábbi előzmények importálása a Spotify adatletöltéséből (ZIP vagy JSON), az importált lejátszások törlése | kész, az import nyilvános mintafájllal tesztelve |
| Élő követés: a Spotify éppen szóló számának lekérdezése (lejátszás közben 5 mp-enként, egyébként percenként), 5 mp hallgatás után mentés; alapból bekapcsolva, a beállításokban kikapcsolható | kész, valódi fiókkal tesztelve (telefon, másik készülék, lezárt képernyő) |
| Részletes nézet: egy lejátszásra koppintva alulról felcsúszó lap (borító, cím, album, előadók, idő, hossz, megjelenés: az album dátuma, eltérés esetén a zeneszám eredeti éve is, műfajok, megnyitás a Spotifyban) | kész, emulátoron ellenőrizve |
| Műfajok zeneszámonként: a zeneszám és a fő előadó műfajai a MusicBrainzből, a Wikidatából és a Discogsból, súlyozottan összevonva, a nevek a műfajtérkép szerint egységesítve (pl. „Drum & Bass” = „drum and bass”); a háttérben minden mentett lejátszáshoz; tárolás a lejátszásnál, havi műfajszámlálók a statisztikákhoz; szabályváltozáskor egyszeri újrafeldolgozás | kész, telefonon ellenőrizve (az újrafeldolgozás után egy keresztény rock dal négy műfajt kapott) |
| Statisztikák: heti, havi és éves nézet, összevetés a saját szokásos hallgatással (az elmúlt három hónap átlaga, évnél az előző év); műfaji változatosság, új előadók és műfajok, a 3 fő előadó részesedése, hallgatási adatok oszlopdiagrammal (a hallgatási idő a ténylegesen lejátszott idő), műfajok aránya és időbeli alakulása (kapcsolóval a műfaj nélküli lejátszások), komfortzóna a teljes eddigi alakulásával és a kezdeti értékkel, toplisták (előadóknál a Spotify előadóképével), hallgatási profil, évtizedek | kész, emulátoron ellenőrizve; a komfortzóna idősorát még nem láttuk hosszabb előzménnyel |
| Figyelmeztetés internetkapcsolat nélkül: az alsó menü fölötti sáv jelzi, hogy a lejátszások addig nem rögzülnek | kész, emulátoron ellenőrizve |
| Előzmények: ugrás egy hónapra vagy évre, onnan újabb és régebbi lejátszások is elérhetők; húzható görgetősáv a nap kijelzésével | kész, emulátoron ellenőrizve |
| Beállítások: választható kezdőoldal, lapozás húzással (kikapcsolható) | kész, emulátoron ellenőrizve |
| Kezdőlap: napi műfaj a felhasználó szokásos műfajaitól a nyújtási szintnek megfelelő távolságra, az odavezető úttal; egy még nem hallgatott, közepesen ismert előadó; három album; egy lejátszási lista; megnyitás a Spotifyban | kész, telefonon ellenőrizve |
| Visszajelzés a napi ajánlásra (tetszik / semleges / nem tetszik, a megadás idejével), a hallgatásból is; a nyújtási szint ehhez igazodik (súlyozott fel-le lépcső, 70%-os cél), a saját hallgatásból becsült kiinduló szintről indul (kevés hallgatásnál 2), az első elutasításig kétszeres lépésekkel, és használat nélkül visszaesik a kiinduló szintre | kész, egységtesztelve, telefonon szimulált napokkal ellenőrizve (2,00 → 2,30 → 15 nap után 2,27; saját kiinduló szint 2,55 → 3,15 → 1,75 → 2,05); hosszabb valódi használat még nem volt |
| Meghallgatás követése: hány dal szólt a napi műfajból, az előadótól és a három album közül hányból, az ajánlástól a következőig (legfeljebb 7 nap) | kész, egységtesztelve, telefonon ellenőrizve |
| Fejlesztői eszközök (csak debug változatban, a Beállítások legalján, a kijelentkezés alatt egy külön színű, „For developers only” kártyán, összecsukva): a kezdőlap dátuma +1 / +7 / +15 nappal léptethető, ilyenkor a kezdőlapon figyelmeztető sáv látszik; a szimulált napok a `discoverySimulated` csomópontba kerülnek és törölhetők | kész, telefonon ellenőrizve |
| Felidézés: rég (60 napja nem) hallgatott előadó a legtöbbet hallgatott albumával, rég hallgatott műfaj | kész, telefonon ellenőrizve |
| Heti összegzés és saját heti célok a felhasználó átlaga alapján javasolt értékkel | kész, a célválasztó telefonon ellenőrizve; elért célt még nem láttunk |
| Műfajtérkép: a Wikidata műfaji kapcsolataiból és az előadók közös műfajaiból épülő gráf (`tools/genre_graph.py`), az alkalmazás magával viszi | kész, egységtesztelve |

Ismert hibák és korlátok: a felület még nem végleges; régi Chrome / Android System WebView (pl. 87-es) mellett a Spotify hozzájárulási képernyője üres marad, ilyenkor ezeket frissíteni kell; ha regisztrációkor a profil mentése nem sikerül, a fiókhoz nem tartozik profil; a Spotify fejlesztői módja miatt csak a Spotify fejlesztői felületén felvett felhasználók csatlakozhatnak; a Spotify egyszerre csak az utolsó 50 lejátszást adja vissza, így ha két szinkronizálás között ennél több szám szól, a többlet elvész; az Android a háttérfeladatokat késleltetheti; podcastokat a Spotify nem ad vissza; a Spotify a rövid ideig hallgatott számokat következetlenül veszi fel a listájába; az importált lejátszásokhoz nincs borítókép; az élő követés több energiát használ, halk állandó értesítéssel jár, és újraindítás után csak az alkalmazás megnyitásakor indul; a korábban összekapcsolt fiókokat az élő követéshez egyszer újra össze kell kapcsolni; a statisztikák az előadókat név szerint egyeztetik, és a szokásos értékekhez néhány hét előzmény kell; a csak a Spotify listájából ismert lejátszások hallgatási ideje becslés (a két lejátszás közti idő, legfeljebb a szám hossza), és a régebben importált lejátszásoknál nincs hallgatási idő, ezeket újra kell importálni; importált előadókhoz nincs előadókép. A napi ajánláshoz a Wikidata lekérdező szolgáltatása, a ListenBrainz és a Spotify kell; ha valamelyik nem érhető el, a háttérfeladat később újrapróbálja, öt sikertelen próba után a kezdőlap újrapróbálás gombot mutat. A műfajtérkép pillanatfelvétel, frissítéséhez a szkriptet újra kell futtatni; a Wikidatában kevés előadóval szereplő műfajok nem kerülnek ajánlásra, és 55 ritka MusicBrainz-műfaj nem kapcsolódik a gráf többi részéhez. A MusicBrainz a fejlesztés idején gyakran foglaltságot jelzett, ez a lejátszások műfajkeresését is lassíthatja.

## Technológiák

Kotlin, Jetpack Compose, MVVM, Hilt, Navigation Compose, DataStore, Firebase Authentication és Realtime Database, Spotify Android auth 5.0.0, Retrofit és OkHttp, kotlinx.serialization, WorkManager, Coil, Vico 2.0.3 (diagramok). Minimum Android 8.0 (API 26), cél API 35.

## Fordítás és futtatás

Előfeltételek: Android Studio (vagy parancssorból JDK 17), Android 8.0+ készülék vagy emulátor.

A tárolóban nincsenek titkos vagy környezetfüggő adatok, ezeket helyben kell megadni:

1. **Firebase:** hozz létre egy projektet `com.borroldan.movefm` csomagnévvel, engedélyezd az e-mail/jelszó alapú hitelesítést, hozz létre egy Realtime Database adatbázist, és tedd közzé benne a [`database.rules.json`](database.rules.json) szabályait (Realtime Database → Rules). A letöltött `google-services.json` fájlt másold az `app/` könyvtárba.
2. **Spotify:** a [Spotify for Developers](https://developer.spotify.com/dashboard) felületén hozz létre egy alkalmazást:
   - Redirect URI: `movefm://callback`
   - Android csomagnév: `com.borroldan.movefm`, és az aláíró kulcs SHA-1 ujjlenyomata (debug kulcsnál: `gradlew signingReport`)
   - User Management: vedd fel a kipróbáló Spotify-fiókok e-mail-címét
3. A projekt gyökerében lévő `local.properties` fájlba írd be a kliensazonosítót:
   ```
   spotify.clientId=<a Spotify alkalmazás Client ID-ja>
   # nem kötelező: a Discogs műfajforráshoz, és a MusicBrainz által kért kapcsolattartási cím
   discogs.token=<Discogs személyes hozzáférési token>
   musicbrainz.contact=<weboldal vagy e-mail-cím>
   ```

Fordítás és telepítés:

```
gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Tesztek:

```
gradlew testDebugUnitTest
gradlew connectedDebugAndroidTest   # futó emulátor vagy csatlakoztatott készülék kell hozzá
```

Próbaadatok: a `tools/fake_history.py` kitalált, a Spotify adatletöltésével azonos formájú előzményt készít (valódi, ismert zeneszámokkal, egyre bővülő műfajokkal), amely az alkalmazás importjával betölthető és egy lépésben törölhető. Az import csak az első szinkronizált lejátszás előtti napokat fogadja el, ezért annak napját kell megadni:

```
python tools/fake_history.py --until 2026-11-20 --weeks 30
```

Az így készült képernyőképeken jelezni kell, hogy próbaadatot mutatnak.

Műfajtérkép: a `tools/genre_graph.py` a MusicBrainz műfajlistájából és a Wikidata lekérdező szolgáltatásából építi újra az `app/src/main/assets/genre_graph.json` fájlt. Az első argumentum egy gyorsítótár-könyvtár (a letöltés néhány percig tart, újrafuttatáskor a gyorsítótárból dolgozik):

```
python tools/genre_graph.py <gyorsítótár-könyvtár>
```

Hibakeresés: az alkalmazás a Spotify-összekapcsolás hibáit `MoveFmSpotify`, a szinkronizálást `MoveFmSync`, az Előzmények képernyő és az import hibáit `MoveFmHistory`, az élő követést `MoveFmLive`, a műfajkeresést `MoveFmGenres`, a statisztikákat `MoveFmStats`, a kezdőlapot `MoveFmHome` címkével naplózza (kódokat és tokeneket nem):

```
adb logcat -s MoveFmSpotify MoveFmSync MoveFmHistory MoveFmLive MoveFmGenres MoveFmStats MoveFmHome
```

## Dokumentáció

- A részletes szakmai dokumentáció a szakdolgozat, amely a témavezetőnek PDF-ben kerül átadásra.
- Mesterséges intelligencia használata: [docs/AI-LOG.md](docs/AI-LOG.md)
