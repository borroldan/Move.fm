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
| Élő követés: a Spotify éppen szóló számának lekérdezése (lejátszás közben 5 mp-enként, egyébként percenként), 5 mp hallgatás után mentés; alapból bekapcsolva, a beállításokban kikapcsolható | kész, valódi fiókos próba folyamatban |
| Statisztikák, ajánlások | hiányzik |

Ismert hibák és korlátok: a felület még nem végleges; régi Chrome / Android System WebView (pl. 87-es) mellett a Spotify hozzájárulási képernyője üres marad, ilyenkor ezeket frissíteni kell; ha regisztrációkor a profil mentése nem sikerül, a fiókhoz nem tartozik profil; a Spotify fejlesztői módja miatt csak a Spotify fejlesztői felületén felvett felhasználók csatlakozhatnak; a Spotify egyszerre csak az utolsó 50 lejátszást adja vissza, így ha két szinkronizálás között ennél több szám szól, a többlet elvész; az Android a háttérfeladatokat késleltetheti; podcastokat a Spotify nem ad vissza; a Spotify a rövid ideig hallgatott számokat következetlenül veszi fel a listájába; az importált lejátszásokhoz nincs borítókép; az élő követés több energiát használ, halk állandó értesítéssel jár, és újraindítás után csak az alkalmazás megnyitásakor indul; a korábban összekapcsolt fiókokat az élő követéshez egyszer újra össze kell kapcsolni.

## Technológiák

Kotlin, Jetpack Compose, MVVM, Hilt, Navigation Compose, DataStore, Firebase Authentication és Realtime Database, Spotify Android auth 5.0.0, Retrofit és OkHttp, kotlinx.serialization, WorkManager, Coil. Minimum Android 8.0 (API 26), cél API 35.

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

Hibakeresés: az alkalmazás a Spotify-összekapcsolás hibáit `MoveFmSpotify`, a szinkronizálást `MoveFmSync`, az Előzmények képernyő és az import hibáit `MoveFmHistory`, az élő követést `MoveFmLive` címkével naplózza (kódokat és tokeneket nem):

```
adb logcat -s MoveFmSpotify MoveFmSync MoveFmHistory MoveFmLive
```

## Dokumentáció

- A részletes szakmai dokumentáció a szakdolgozat, amely a témavezetőnek PDF-ben kerül átadásra.
- Mesterséges intelligencia használata: [docs/AI-LOG.md](docs/AI-LOG.md)
