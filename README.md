# Move.fm

Android alkalmazás, amely a felhasználó Spotify-os hallgatási előzményeit követi, műfaji statisztikákat készít belőlük, és ajánlásokkal segít bővíteni a zenei ízlést. Szakdolgozati projekt (SZTE Informatikai Intézet, programtervező informatikus BSc).

## Jelenlegi állapot

| Funkció | Állapot |
|---|---|
| Regisztráció (felhasználónév, e-mail, jelszó), bejelentkezés, kijelentkezés (Firebase Authentication); ha a profil mentése regisztrációkor nem sikerül, a készülék megőrzi, és a következő bejelentkezéskor vagy a fiókkártya megnyitásakor pótolja (más készüléken az e-mail-cím @ előtti része lesz a felhasználónév) | kész; a név mező törlése után a regisztrációs űrlap telefonon ellenőrizve; a profil pótlása egységtesztelve, valódi hibával nem próbálva |
| Bemutató az első indításkor: három rövid oldal (mire való az alkalmazás; a hallgatás gyűjtése és statisztikái, azzal, hogy az élő követés az alkalmazás megnyitásakor indul, és a telefon újraindítása után egyszer meg kell nyitni; a napi műfaj), majd „Create an account” / „I already have an account”, amely a regisztrációs, illetve a bejelentkezési oldalra visz; lapozható, „Skip” gombbal átugorható; csak egyszer jelenik meg, és a már bejelentkezett felhasználóknak sem | kész, telefonon ellenőrizve (a fejlesztői gombbal újra előhozva: lapozás gombbal és húzással, regisztrációs oldal, onnan vissza a bejelentkezésre, újraindítás után a bejelentkezés jön) |
| Profil (a beállítások tetején, fiókkártyán a felhasználónévvel és az e-mail-címmel; külön profilfül nincs), világos és sötét téma | kész, telefonon ellenőrizve |
| Felület: a hosszabb magyarázatok ⓘ gomb mögött, felcsúszó lapon; a beállítások és a kezdőlap meghallgatás része összecsukható kártyák egysoros összefoglalóval, a nyitott/csukott állapotot a készülék megjegyzi | kész, telefonon ellenőrizve; a felület átdolgozása folyamatban |
| Mozgó háttér: a kártyák mögött lassan sodródó lila fények és lassan haladó szinuszhullám-sávok (világos témán világosabb, sötéten mélyebb lila), a beállítások lapon nincs; lapozáskor a háttér lassabban mozog a kártyáknál (mélységérzet); a kártyák 80%-ban fedők, szélük 2 dp-n enyhén elmosódva halványul el. Saját felületre, saját szálon, teljes (8 bites) színmélységgel rajzolódik, a sávok és a fények előre elkészített képek, amelyeket csak eltol. Két minőség: alapból a képernyő hatodnyi felbontásában, 30 képkocka/s; a „Lighter background” kapcsolóval (lassabb telefonokra) nyolcadnyi felbontásban, 10 képkocka/s. A képkockák a kijelző frissítéséhez igazodnak (Choreographer), a mozgás a megjelenés pillanatára számolódik, így egyenletes; lapozás közben a háttér nem rajzol külön képkockákat | kész, telefonon ellenőrizve sötét és világos témán, álló és fekvő tájolásban; processzorhasználat a teszttelefonon (Galaxy A50, debug változat) a kezdőlapon alapból kb. 20%, könnyített módban kb. 7% egy magból, a beállítások lapon és kikapcsolva 0%; a háttér képkockáinak 94–100%-a pontosan két frissítésnyi ideig látszik (korábban, időzítővel, kb. 60%); lapozáskor a képkockaidő medián 13 ms háttérrel és nélküle is |
| Kezdőképernyő (AndroidX SplashScreen) új alkalmazásikonnal (növekvő hanghullám lila alapon, az értesítés ikonja is ez); a logó megvárja, hogy az oldal akadás nélkül rajzolódjon (legfeljebb 0,7 mp), majd megnő és elhalványul | kész, telefonon ellenőrizve; fordított (release) változatban az átmenet látszik, a debug változat lassú első képkockái miatt ott nem; Android 15-ös emulátoron az Android 12-től érvényes kezdőképernyő is a vártnak megfelelő |
| Mozgás: a kártyák alkalmazásnyitáskor egyszer beúsznak (elhalványulás és 16 dp emelkedés, egymás után); a napi műfaj neve beúszik, a borítók áttűnnek, a visszajelzés gombjai rugóznak és rezgéssel jeleznek, az „Enjoyed it” lila pöttyöket szór; csere: a régi műfaj kicsúszik, az új becsúszik; a statisztika számai felszámolnak, a diagramok és sávok egyszer kitöltődnek; a felfedező mutatója rugózva áll be; töltés közben lila csillogó helykitöltők; a statisztika diagramjai a lila témához igazodnak (színvak-ellenőrzött színekkel). A mozgó háttér, a kezdő animáció és a kártyák beúszása az „Appearance and pages” kártyán kikapcsolható; a telefon „Animációk eltávolítása” beállítását az alkalmazás követi | kész; telefonon ellenőrizve a háttér, a beúszás, a helykitöltők, a számlálás, a diagramok és a mutató; a visszajelzés rezgése és pöttyszórása nincs kipróbálva (a valódi értékelést nem akartuk módosítani) |
| Tájolás és széles kijelző: fekvő helyzetben oldalsó navigációs sáv, a kezdőlap és a statisztika két oszlopban, az előzmények és a beállítások középre igazítva, olvasható szélességben; a rendszersávok (állapotsor, navigációs gombok) az alkalmazás saját sötét/világos beállítását követik | kész, telefonon ellenőrizve fekvő tájolásban (a fejlesztői kártya tájolásgombjaival) |
| Spotify-fiók összekapcsolása (PKCE, kliens titok nélkül) | kész, valódi fiókkal tesztelve |
| A kapcsolat a Move.fm-fiókhoz kötődik, más készüléken is megmarad | kész, valódi fiókkal tesztelve |
| Spotify-fiók leválasztása a beállítások fiókkártyáján | kész, valódi fiókkal tesztelve |
| A tokenek titkosított tárolása a készüléken (Android Keystore, AES-GCM); a tokenek a tulajdonos Move.fm-fiókhoz kötöttek, így egy később ugyanazon a telefonon bejelentkező másik fiók nem kapja meg és nem töltheti fel őket | kész, egységtesztelve; telefonon a meglévő kapcsolat a frissítés után is működik |
| Hozzáférési token megújítása (a lecserélt frissítő token szinkronizálásával) | kész, egységtesztelve |
| Hallgatási előzmények gyűjtése a háttérben és az Előzmények képernyő | kész, valódi fiókkal részben tesztelve |
| A szinkronizálás gyakorisága a beállításokban (5 / 15 / 30 / 60 perc, alapértelmezés 30); bekapcsolt élő követésnél „Backup check for missed listens every” a neve, és a magyarázata szerint a kimaradt lejátszásokat pótolja (például újraindítás után) | kész, telefonon ellenőrizve |
| Korábbi előzmények importálása a Spotify adatletöltéséből (ZIP vagy JSON), az importált lejátszások törlése | kész, az import nyilvános mintafájllal tesztelve |
| Élő követés: a Spotify éppen szóló számának lekérdezése (lejátszás közben 5 mp-enként, egyébként percenként), 5 mp hallgatás után mentés; alapból bekapcsolva, a beállításokban kikapcsolható | kész, valódi fiókkal tesztelve (telefon, másik készülék, lezárt képernyő) |
| Részletes nézet: egy lejátszásra koppintva alulról felcsúszó lap (borító, cím, album, előadók, idő, hossz, megjelenés: az album dátuma, eltérés esetén a zeneszám eredeti éve is, műfajok, megnyitás a Spotifyban) | kész, emulátoron ellenőrizve |
| Műfajok zeneszámonként: a zeneszám és a fő előadó műfajai a MusicBrainzből, a Wikidatából és a Discogsból, súlyozottan összevonva, a nevek a műfajtérkép szerint egységesítve (pl. „Drum & Bass” = „drum and bass”); a háttérben minden mentett lejátszáshoz; tárolás a lejátszásnál, havi műfajszámlálók a statisztikákhoz; szabályváltozáskor egyszeri újrafeldolgozás | kész, telefonon ellenőrizve (az újrafeldolgozás után egy keresztény rock dal négy műfajt kapott) |
| Statisztikák: heti, havi és éves nézet, összevetés a saját szokásos hallgatással (az elmúlt három hónap átlaga, évnél az előző év); műfaji változatosság, új előadók és műfajok, a 3 fő előadó részesedése, hallgatási adatok oszlopdiagrammal (a hallgatási idő a ténylegesen lejátszott idő), műfajok aránya és időbeli alakulása (kapcsolóval a műfaj nélküli lejátszások), komfortzóna a teljes eddigi alakulásával és a kezdeti értékkel, toplisták (előadóknál a Spotify előadóképével; kép és albumborító nélküli, például csak importból ismert előadónál személyt ábrázoló ikonnal), hallgatási profil, évtizedek | kész, emulátoron ellenőrizve; a komfortzóna idősorát még nem láttuk hosszabb előzménnyel |
| Figyelmeztetés internetkapcsolat nélkül: az alsó menü fölötti sáv jelzi, hogy a lejátszások addig nem rögzülnek | kész, emulátoron ellenőrizve |
| Előzmények: ugrás egy hónapra vagy évre, onnan újabb és régebbi lejátszások is elérhetők; húzható görgetősáv a nap kijelzésével | kész, emulátoron ellenőrizve |
| Beállítások: választható kezdőoldal, lapozás húzással (kikapcsolható) | kész, emulátoron ellenőrizve |
| Kezdőlap (a fülön „Home”, iránytű ikonnal): napi műfaj a felhasználó szokásos műfajaitól a nyújtási szintnek megfelelő távolságra, az odavezető úttal; egy még nem hallgatott, közepesen ismert előadó; három album; egy lejátszási lista; megnyitás a Spotifyban; ha a szint közelében 5-nél kevesebb nem hallott műfaj van, a legutóbbi 13 hétben legkevesebbet hallgatott műfajok egészítik ki a jelölteket, és a kártya ezt jelzi | kész, telefonon ellenőrizve; a kiegészítés csak egységtesztelve (a szerző adataival nem áll elő) |
| Visszajelzés a napi ajánlásra („Did you enjoy this stretch?”: Enjoyed it / So-so / Not for me, a megadás idejével; a kártya kiírja, hogy a válasz a következő műfaj távolságát állítja, nem a stílusát), a hallgatásból is; a nyújtási szint ehhez igazodik (súlyozott fel-le lépcső, 70%-os cél), a saját hallgatásból becsült kiinduló szintről indul (kevés hallgatásnál 2), az első elutasításig kétszeres lépésekkel, és használat nélkül visszaesik a kiinduló szintre | kész, egységtesztelve, telefonon szimulált napokkal ellenőrizve (2,00 → 2,30 → 15 nap után 2,27; saját kiinduló szint 2,55 → 3,15 → 1,75 → 2,05); hosszabb valódi használat még nem volt |
| Meghallgatás követése: hány dal szólt a napi műfajból (a műfaj 5 dal után számít meghallgatottnak), az előadótól és a három album közül hányból, az ajánlástól a következőig (legfeljebb 7 nap) | kész, egységtesztelve, telefonon ellenőrizve |
| Értékelés nélküli jelzések: ha a felhasználó nem értékel, az ajánlott előadók 3 dala tetszésnek, a műfaj 5 dala vagy a saját felfedezés (5 dal olyan műfajokból, amelyeket az utolsó 7 napban hallott először, és legalább a szintnyi távolságra vannak) fél tetszésnek számít; a hallgatás hiánya sosem csökkenti a szintet | kész, egységtesztelve; valódi használattal még nem próbálva |
| Fejlesztői eszközök (csak debug változatban, a Beállítások legalján, a kijelentkezés alatt egy külön színű, „For developers only” kártyán, összecsukva): a kezdőlap dátuma +1 / +7 / +15 nappal léptethető, ilyenkor a kezdőlapon figyelmeztető sáv látszik; a szimulált napok a `discoverySimulated` csomópontba kerülnek és törölhetők; a napi emlékeztető azonnal elküldhető; a tájolás fekvőre, állóra vagy a telefon szerintire állítható (a telefon beállításainak módosítása nélkül); a „Show the first-start intro” gomb megerősítés után kijelentkeztet, és az első indításkori bemutatót nyitja meg, a fiók, az adatok és a többi beállítás megmarad | kész, telefonon ellenőrizve |
| „Show me another”: a napi műfaj naponta egyszer, értékelés előtt másikra cserélhető ugyanazon a szinten; nem számít értékelésnek, a lecserélt műfaj 30 napig nem jön újra; értékelés előtt a „Go back to …” gombbal visszaállítható az eredeti, ekkor aznap több csere nincs | kész, egységtesztelve, telefonon szimulált napon ellenőrizve (happy hardcore → operatic pop → vissza happy hardcore) |
| Korábbi ajánlások: a napi kártya jobbra igazított „Past picks” gombja (óra ikon) alulról felcsúszó lapon mutatja a korábbi napokat, soronként a műfajt és az előadót a kis profilképével, alatta a három albumot, az értékelés ikonjával; görgetéskor régebbieket tölt; az értékelés ikonja színezett körben a sor jobb szélén | kész, telefonon ellenőrizve |
| Műfajfelfedező: a kezdőlapon a napi ajánlás alatti saját kártya („Explore nearby genres”) mutatja a távolságcsíkot és a zóna három, naponta változó műfaját, egy műfajra koppintva annak lapja nyílik meg; a felfedezőben jobb oldali kis görgethető kerékkel öt sáv választható (Closest, Closer, Your zone, Further out, Far out) a nyújtási szinthez mérve, egy sáv a távolságot jelző csíkon; a lista a sáv ismeretlen műfajait mutatja (út, távolság, előadók száma); ha egy sávban 10-nél kevesebb nem hallott műfaj van, a legkevesebbet hallgatottak egészítik ki („You've played it N times lately” jelöléssel); koppintásra alulról felcsúszó lap a Wikipédia-cikk első bekezdésével, a cikkre és a CC BY-SA licencre mutató hivatkozással (ha nincs, a Wikidata rövid leírásával), három nem hallgatott előadóval és egy lejátszási listával; a felfedezőben adott tetszés nem értékelés, de az új, távoli műfajok hallgatása a szintet is emeli (lásd fent) | kész, egységtesztelve, telefonon ellenőrizve (egy műfaj részletei kb. 12 mp alatt töltődnek be, utána a munkamenetben gyorsítótárból) |
| Napi emlékeztető: a Beállítások „Notifications” részében be- és kikapcsolható (alapból ki), az idő választható (alapból 18:00); értesítés a napi műfajjal, ha a kezdőlapot aznap még nem nyitották meg; koppintásra a kezdőlap nyílik; Android 13-tól engedélyt kér | kész, egységtesztelve; az ütemezés, az időválasztó és a koppintás telefonon ellenőrizve, az értesítést a szerző a telefonján kipróbálta; az engedélykérés Android 15-ös emulátoron kipróbálva (engedélyezés, elutasítás, a beállítások megnyitása, az értesítés megjelenése); két elutasítás után a kapcsoló addig semmit sem jelzett, azóta megjelenik a „Notifications from Move.fm are turned off…” figyelmeztetés |
| Felidézés: rég (60 napja nem) hallgatott előadó a legtöbbet hallgatott albumával, rég hallgatott műfaj | kész, telefonon ellenőrizve |
| Heti összegzés és saját heti célok a felhasználó átlaga alapján javasolt értékkel | kész, a célválasztó telefonon ellenőrizve; elért célt még nem láttunk |
| Műfajtérkép: a Wikidata műfaji kapcsolataiból és az előadók közös műfajaiból épülő gráf (`tools/genre_graph.py`), az alkalmazás magával viszi | kész, egységtesztelve |

Felhasználói kipróbálás: három ismerős használta a fejlesztői változatot a saját telefonján; egyikük körülbelül egy hét után abbahagyta, ketten legalább két hétig használták.

Ismert hibák és korlátok: régi Chrome / Android System WebView (pl. 87-es) mellett a Spotify hozzájárulási képernyője üres marad, ilyenkor ezeket frissíteni kell; a Spotify fejlesztői módja miatt csak a Spotify fejlesztői felületén felvett felhasználók csatlakozhatnak; a Spotify egyszerre csak az utolsó 50 lejátszást adja vissza, így ha két szinkronizálás között ennél több szám szól, a többlet elvész; az Android a háttérfeladatokat késleltetheti; podcastokat a Spotify nem ad vissza; a Spotify a rövid ideig hallgatott számokat következetlenül veszi fel a listájába; az importált lejátszásokhoz nincs borítókép; az élő követés több energiát használ, halk állandó értesítéssel jár, és újraindítás után csak az alkalmazás megnyitásakor indul; a korábban összekapcsolt fiókokat az élő követéshez egyszer újra össze kell kapcsolni; a statisztikák az előadókat név szerint egyeztetik, és a szokásos értékekhez néhány hét előzmény kell; a csak a Spotify listájából ismert lejátszások hallgatási ideje becslés (a két lejátszás közti idő, legfeljebb a szám hossza), és a régebben importált lejátszásoknál nincs hallgatási idő, ezeket újra kell importálni; importált előadókhoz nincs előadókép. A napi ajánláshoz a Wikidata lekérdező szolgáltatása, a ListenBrainz és a Spotify kell; ha valamelyik nem érhető el, a háttérfeladat később újrapróbálja, öt sikertelen próba után a kezdőlap újrapróbálás gombot mutat. A műfajtérkép pillanatfelvétel, frissítéséhez a szkriptet újra kell futtatni; a Wikidatában kevés előadóval szereplő műfajok nem kerülnek ajánlásra, és 55 ritka MusicBrainz-műfaj nem kapcsolódik a gráf többi részéhez. A MusicBrainz a fejlesztés idején gyakran foglaltságot jelzett, ez a lejátszások műfajkeresését is lassíthatja. A műfajfelfedező egy műfaj részleteit néhány (a próbán kb. 12) másodperc alatt tölti be, mert a Wikidatát, a ListenBrainzt és a Spotifyt is meg kell kérdeznie. A napi emlékeztető az Android energiatakarékossága miatt néhány percet késhet, és csak akkor jelenik meg, ha a telefonon a Move.fm értesítései engedélyezve vannak. Frissen telepített alkalmazásnál, főleg a debug változatban, az első képkockák lassúak (az oldal első felépítése), ilyenkor a kezdőképernyő átmenete elmaradhat. A logót az Android az indulás idejére mindig megmutatja, a kapcsoló csak az átmeneti animációt kapcsolja ki; Android 12+ készüléken (ahol a rendszer saját kezdőképernyője fut) még nincs kipróbálva.

## Technológiák

Kotlin, Jetpack Compose, MVVM, Hilt, Navigation Compose, DataStore, Firebase Authentication és Realtime Database, Spotify Android auth 5.0.0, Retrofit és OkHttp, kotlinx.serialization, WorkManager, Coil, Vico 2.0.3 (diagramok), AndroidX Core SplashScreen 1.2.0 (kezdőképernyő). Minimum Android 8.0 (API 26), cél API 35.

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
