# Medication Organizer

Mobilny frontend kasetki EL COMP. Android i iOS korzystają ze wspólnego powitania, ekranu Dzisiaj i dolnych zakładek napisanych w Kotlin i Compose Multiplatform.

## Pobranie projektu

`codex/mvp-frontend` jest aktywną gałęzią integracyjną frontendu. Obowiązuje do czasu uzgodnionego przeniesienia MVP na `main`.

```sh
git clone --branch codex/mvp-frontend https://github.com/az2kxx/fe-medication-organizer.git
cd fe-medication-organizer
```

## Środowisko

- JDK 21 i Gradle Wrapper dołączony do repozytorium.
- Android Studio oraz Android SDK Platform 36 i Build Tools 35.0.0. Aplikacja obsługuje Androida od API 24.
- macOS na Apple Silicon oraz Xcode 26.2 do pracy nad iOS. Aplikacja obsługuje iOS od wersji 16 na urządzeniach i symulatorach arm64.

## Android

Otwórz katalog repozytorium w Android Studio, ustaw JDK 21 jako Gradle JDK i wskaż lokalny Android SDK. Uruchom konfigurację `androidApp` na emulatorze lub urządzeniu. W terminalu ustaw `JAVA_HOME` na JDK 21 i `ANDROID_HOME` na katalog Android SDK.

```sh
./gradlew :androidApp:assembleDebug :androidApp:testDebugUnitTest :composeApp:testAndroidHostTest
```

APK pojawi się w `androidApp/build/outputs/apk/debug/`. Testy `androidApp` obejmują rejestrację i logowanie w demo, walidację profilu, izolację kont po wylogowaniu oraz odtworzenie preferencji demo po ponownym utworzeniu aktywności. Sprawdzają też wyszukiwanie modelu kasetki po kodzie, układ przegródek i blokadę wyboru modelu nieaktywnego, nawigację w PL i EN oraz dostęp do kontrolek przy skali systemowej 200%. Testy hosta w `composeApp` sprawdzają kontrakt auth, sesję, transport oraz przebieg demo.

Lista leków prowadzi do szczegółów, edycji i statusów FE-11 oraz edytora harmonogramu FE-12. Testy `MedicationScheduleFlowTest` sprawdzają cały przepływ, a `ScheduleEditorTest`, `ScheduleDraftTest` i `ScheduleContractTest` walidację i kontrakt. [Interfejs edytora i obowiązki hosta](docs/architecture.md#edytor-harmonogramu-fe-12)

## iOS

Otwórz `iosApp/iosApp.xcodeproj`, wybierz schemat `iosApp` i uruchom go na symulatorze iPhone’a. Faza budowania w Xcode kompiluje framework Kotlin. Dla kompilacji z terminala ustaw `JAVA_HOME` i użyj Xcode 26.2.

```sh
export JAVA_HOME="$(/usr/libexec/java_home -v 21)"
xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp \
  -configuration Debug -destination 'generic/platform=iOS Simulator' \
  -derivedDataPath build/xcode CODE_SIGNING_ALLOWED=NO build
```

Polecenie sprawdza kompilację aplikacji i frameworka dla symulatora. Do testu sesji w `LIVE` uruchom aplikację poleceniem **Run** w Xcode. Przy budowaniu z terminala dla symulatora użyj `CODE_SIGNING_ALLOWED=YES CODE_SIGN_IDENTITY=-`, aby aplikacja miała dostęp do Keychain. Testy transportu i demo uruchomisz poleceniem `:composeApp:testAndroidHostTest` z sekcji Android. Jeśli uruchamiasz aplikację na urządzeniu, wybierz swój zespół w ustawieniach podpisywania Xcode.

### Nawigacja i dostępność na iOS

1. Uruchom schemat `iosApp` w konfiguracji Debug na symulatorze. Zostaw domyślny tryb `MOCK`.
2. Wybierz **Wypróbuj demo**, aby zalogować się na fikcyjne konto i otworzyć Dzisiaj. Przejdź do kasetki główną akcją, otwórz Przygotowanie i wróć do Kasetki. Otwórz Historię dolną zakładką i wróć zakładką Dzisiaj.
3. Z Dzisiaj otwórz Ustawienia i sprawdź adres e-mail konta demo. W edycji profilu spróbuj zapisać pustą nazwę i sprawdź komunikat przy polu. Zapisz fikcyjną nazwę i sprawdź ją w Ustawieniach po wylogowaniu i ponownym zalogowaniu na to samo konto.
4. W Ustawieniach włącz tryb uproszczony i wysoki kontrast, wybierz tekst 200% i zapisz. Na ekranie Dzisiaj sprawdź pierwszą oczekującą dawkę dla lokalnej daty albo komunikat o pustym planie oraz przycisk do kasetki. Zamknij aplikację, uruchom ją ponownie i wybierz **Wypróbuj demo**. Sprawdź ekran Dzisiaj i zapisane wartości w Ustawieniach.
5. Powtórz przebieg w PL i EN. Zwiększ tekst także w ustawieniach systemowych i sprawdź, czy formularz, główne przyciski i cztery zakładki pozostają dostępne. Z VoiceOver sprawdź kolejność fokusu, etykiety pól, odczyt wyboru skali, przełączników, zakładek i błędu przy polu. W symulatorze sprawdzisz etykiety i role przez Accessibility Inspector. [Testowanie dostępności w aplikacji](https://developer.apple.com/documentation/accessibility/performing-accessibility-testing-for-your-app)

### Plan dnia i tygodnia w demo

Wybierz **Wypróbuj demo** i otwórz plan z ekranu **Dzisiaj**. Wybierz tydzień, następnie poniedziałek w okresie obowiązywania demonstracyjnego leku (od 2 listopada 2026). Zobaczysz dawkę o 08:00. Wybierz wtorek, by sprawdzić pusty dzień. Możesz zmienić aktywną kasetkę i wrócić do bieżącej daty. Widok korzysta z zapisanych harmonogramów w MOCK. Interaktywna przegródka jest częścią [FE-10](https://github.com/az2kxx/fe-medication-organizer/issues/10).

Przy oczekującej dawce na ekranie **Dzisiaj** lub w planie wybierz **Zgłoś dawkę leku**, zaznacz **Przyjęto** lub **Pominięto** i zapisz. Po zamknięciu formularza otwórz **Historię**. Pierwszy widoczny zakres obejmuje planowaną datę zgłoszonej dawki.

### Dodanie leku w demo na iOS

1. Uruchom `iosApp` na symulatorze z Xcode w domyślnym `MOCK`. Wybierz **Wypróbuj demo → Leki → Dodaj lek**.
2. Wpisz fikcyjną nazwę „Lek testowy”, ilość dawki `0,5`, jednostkę `tabletki` i datę początku `2026-02-30`. Wybierz **Zapisz lek** i sprawdź komunikat przy dacie. Zmień początek na `2026-11-02`, wpisz `2026-11-01` jako datę końca i spróbuj zapisać ponownie, by sprawdzić komunikat o kolejności dat.
3. Ustaw koniec na `2026-11-03`, zapisz i sprawdź, czy „Lek testowy” pojawił się na liście. Otwórz inną zakładkę i wróć do Leków, aby potwierdzić ponowny odczyt. [Żądanie i odpowiedź demo](docs/api-contract.md#dodanie-leku-post-apimedications)

### Leki i harmonogram w MOCK

1. Wybierz **Wypróbuj demo → Leki → Dodaj lek**. Wpisz fikcyjną nazwę, ilość `0,25`, jednostkę `ml` i datę początku, następnie zapisz.
2. Wybierz lek na liście. **Edytuj dane leku** pozwala zmienić wszystkie pola; **Zawieś w planie**, **Wznów w planie** i potwierdzane **Dezaktywuj wpis** zmieniają status z zachowaniem wcześniejszych potwierdzeń.
3. Wybierz **Harmonogram leku**, aktywną kasetkę, dni i co najmniej jedną godzinę. Pora dnia jest osobnym, opcjonalnym wyborem. Daty określają okres reguły; godziny `8:00` i `08:00` oznaczają tę samą godzinę.
4. Zapis przenosi do szczegółów i pobiera świeży podgląd siedmiu dni od dzisiejszej lokalnej daty lub początku harmonogramu, jeśli jest późniejszy, tylko dla tego leku. Zakończony harmonogram pokazuje pusty bieżący zakres. Dawka bez pasującej przegródki pozostaje widoczna z neutralnym komunikatem. Ponowne wejście do edytora odczytuje zapisane reguły.
5. Rekreacja aktywności Androida zachowuje kontekst leku i niezapisany formularz. Dane leków i harmonogramów w MOCK są w pamięci instancji usług; wylogowanie, reset demo lub zakończenie procesu przywraca dane demonstracyjne. Trwały zapis preferencji konta demo pozostaje odrębny.

To zakres FE-11/FE-12. Cyfrowa kasetka, pełny ekran Dzisiaj, historia i kreator przygotowania mają własne tickety. Trasy demo pozostają osobne od [kontraktu LIVE](docs/api-contract.md#leki-i-harmonogramy-live-fe-21).

## Tryby pracy

Aplikacja domyślnie uruchamia się w `MOCK` ze scenariuszem `NORMAL`. Interfejs pokazuje aktywny tryb oraz nazwę scenariusza, jeśli wybrano inny niż domyślny. W `MOCK` możesz wypróbować fikcyjne konto lub użyć formularzy rejestracji i logowania. W `LIVE` **Zacznij** otwiera logowanie do wskazanego backendu. Leki i harmonogramy działają w obu trybach. Plan, przygotowanie i historia są dostępne w `MOCK`. [Kontrakt API](docs/api-contract.md)

Sesja `MOCK` istnieje w pamięci procesu. `LIVE` przechowuje token i czas wygaśnięcia w bezpiecznym magazynie platformy. Po ponownym uruchomieniu aplikacja może przywrócić ważną sesję dla tego samego adresu API. Wylogowanie, wygaśnięcie sesji lub odpowiedź `401` z chronionej trasy kieruje do logowania. [Obsługa sesji](docs/architecture.md#obsługa-sesji)

W obu trybach **Dzisiaj → Ustawienia** pozwala zapisać tryb uproszczony, kontrast i skalę tekstu. W `LIVE` ustawienia należą do zalogowanego konta. Na nowym koncie aplikacja tworzy preferencje przy pierwszym odczycie. Aby sprawdzić zapis, zmień jedno ustawienie, zapisz je i uruchom ponownie aplikację z tym samym adresem API. W `MOCK` ustawienia wbudowanego konta demo są przechowywane na urządzeniu. Edycja nazwy profilu działa w `MOCK`. [Kontrakt API](docs/api-contract.md)

Parametry startowe poniżej działają w konfiguracji `Debug`. W `LIVE` podaj sam origin, np. `https://api.example.com`. Repozytorium dodaje ścieżkę `/api`. Z lokalnym backendem połączysz się przez HTTP pod adresami z przykładów. Dla zdalnego backendu użyj HTTPS.

### Konfiguracja Androida

Uruchom emulator i zainstaluj build debug. Każde polecenie `adb` uruchamia aplikację z własnym zestawem parametrów.

```sh
./gradlew :androidApp:installDebug

adb shell am start -S -n com.elcomp.medicationorganizer/.MainActivity \
  --es api_mode MOCK --es mock_scenario API_ERROR

adb shell am start -S -n com.elcomp.medicationorganizer/.MainActivity \
  --es api_mode LIVE --es api_base_url http://10.0.2.2:8080
```

`10.0.2.2` to adres hosta widziany przez emulator Androida. Przykład `LIVE` zakłada lokalny backend na porcie 8080.

### Konfiguracja iOS

W Xcode otwórz `Edit Scheme → Run → Arguments → Environment Variables` dla schematu `iosApp`. Ustaw zmienne dla jednego trybu i uruchom aplikację na symulatorze.

| Tryb | Aktywne zmienne |
| --- | --- |
| `MOCK` z błędem API | `ELCOMP_API_MODE=MOCK` i `ELCOMP_MOCK_SCENARIO=API_ERROR` |
| `LIVE` z lokalnym backendem | `ELCOMP_API_MODE=LIVE` i `ELCOMP_API_BASE_URL=http://127.0.0.1:8080` |

Przy zmianie trybu odznacz `ELCOMP_API_BASE_URL` dla `MOCK` lub `ELCOMP_MOCK_SCENARIO` dla `LIVE`. W razie błędnej konfiguracji aplikacja pokazuje komunikat i uruchamia lokalny `MOCK`.

### Przebieg demo

Wybierz **Wypróbuj demo**, aby od razu zalogować się na fikcyjne konto. Jeśli otworzysz formularz **Zaloguj się**, użyj `alex@example.com` i hasła `example-password`. Aby sprawdzić rejestrację, załóż konto z nowym adresem w domenie `example.com`, `example.org` lub `example.net`. Po rejestracji aplikacja otworzy logowanie z uzupełnionym adresem e-mail. W `LIVE` użyj konta z danego środowiska backendu.

Testy oraz kod funkcji mogą tworzyć `AppServices.create(ApiSettings.Mock())` lub podać scenariusz w `ApiSettings.Mock(scenario)`.

| Scenariusz | Zachowanie transportu demo |
| --- | --- |
| `NORMAL` | Początkowe dane demonstracyjne i działające mutacje. |
| `EMPTY` | Puste listy leków, dawek i historii. Kasetka pozostaje dostępna do dodania planu. |
| `SLOW` | Każda odpowiedź jest opóźniona o 750 ms. |
| `OFFLINE` | Każde żądanie daje bezpieczny błąd sieci `NETWORK`. |
| `API_ERROR` | Każde żądanie zwraca HTTP `503`, które klient mapuje na `SERVER`. |

W `NORMAL` zaloguj fikcyjne konto przez `services.signIn(LoginRequest(...))` przed odczytem planu z `services.demo`. Dla `DEMO_DATE` (`2026-11-02`) i `DEMO_ORGANIZER_ID` (`1`) dodaj lek, przypisz mu dawkę o 20:00 i odczytaj plan ponownie. Przygotuj przegródki zgodnie z planem, oznacz przyjęcie jednej dawki i pominięcie drugiej. Kolejny odczyt historii pokaże obie deklaracje.

Wylogowanie przywraca przypisania kasetek, roboczy plan, przygotowanie i historię do stanu początkowego. Konto utworzone w bieżącej instancji `AppServices` zachowuje profil i preferencje do ponownego zalogowania w tej instancji. Preferencje wbudowanego konta `alex@example.com` host zapisuje na urządzeniu. `resetDemo()` przywraca początkową listę kont i domyślne preferencje. Instancję utworzoną bezpośrednio w teście zwolnij po sprawdzeniu przez `close()`.

### Cyfrowa kasetka

Wybierz **Wypróbuj demo → Kasetka → Otwórz przegródki**. W widoku **Cała kasetka** otwórz poniedziałkową przegródkę poranną. W domyślnym planie demonstracyjnym zobaczysz lek o 08:00. Otwórz wieczorną przegródkę, a potem przełącz **Dzień**, żeby obejrzeć układ dla jednej daty.

W LIVE wybierz **Kasetka → Dodaj kasetkę**, wybierz model, wpisz opcjonalną nazwę i naciśnij **Przypisz kasetkę**. Możesz przypisać ten sam model drugi raz jako osobny egzemplarz. Zaznacz kasetkę i wybierz **Ustaw jako domyślną**. Po wylogowaniu i ponownym zalogowaniu sprawdź, która kasetka ma oznaczenie „domyślna”. Przycisk **Wyczyść wybór domyślnej kasetki** zachowuje oba przypisania. [Kontrakt przypisań LIVE](docs/api-contract.md#przypisywanie-kasetki-w-live-fe-21)

### Przypisania kasetek w demo

1. Na symulatorze iOS uruchom `iosApp` w domyślnym `MOCK` i wybierz **Wypróbuj demo**. Otwórz **Kasetka → Zarządzaj kasetkami**. Użyj zapasowej kasetki i sprawdź jej nazwę oraz podsumowanie układu w zakładce Kasetka. W **Przygotowaniu kasetki** sprawdź nazwę tego samego przypisania.
2. Wróć do zarządzania, wybierz znowu pierwszą kasetkę, a zapasową nazwij inaczej i ustaw jako domyślną. Sprawdź, że tylko zapasowa ma oznaczenie domyślnej, a bieżący wybór wskazuje pierwszą kasetkę.
3. Wybierz **Wybierz model kasetki**, otwórz model i wybierz **Wybierz ten model**. Wpisz fikcyjną nazwę i kliknij **Przypisz kasetkę**. Wróć do zarządzania, zdezaktywuj nowe przypisanie, aktywuj je ponownie, a następnie usuń je przez **Usuń przypisanie**. [Kontrakt przypisań](docs/api-contract.md#robocze-przypisania-kasetek-w-mock)

## Leki i harmonogramy LIVE (FE-21)

Używaj wyłącznie fikcyjnych danych i osobnej bazy testowej. W backendzie [d58efc3](https://github.com/Matt1479/medication-organizer/tree/d58efc307514f300b0ad6fae3ad139aca28a591a) ogólna lista i odczyt leku po ID wymagają weryfikacji uprawnień po stronie serwera. Klient pobiera leki przez `GET /api/medications/me`.

1. Uruchom serwer z MySQL i skonfiguruj `LIVE`. Przypisz kasetkę do konta.
2. Otwórz **Leki → Dodaj lek**. Wybierz kasetkę, wpisz fikcyjną nazwę i ilość, wybierz jednostkę i postać. Po zapisie kasetka jest przypisana na stałe do tego wpisu.
3. Otwórz lek i wybierz **Harmonogram leku**. Zaznacz dni i ustaw godziny. Po zapisaniu sprawdź regułę w szczegółach. Otwórz lek ponownie po restarcie i sprawdź przypisanie, status oraz godziny.
4. W edytorze zapisz inną godzinę. Sprawdź najnowszą wersję po ponownym zalogowaniu. Zapisanie samej reguły nie uruchamia w LIVE planu dawek ani przypomnień.

Test UI Androida działa w Robolectric z lokalnym serwerem `http://127.0.0.1:8080`. Na pustej bazie najpierw uruchom poniższy skrypt kasetek, aby wprowadzić aktywny model. Druga komenda tworzy dwa dodatkowe konta, dwa przypisania, lek i wersje harmonogramu. Dane pozostają w bazie. Bez flagi Gradle pomija ten scenariusz.

```sh
python3 scripts/smoke_live_organizers.py
./gradlew :androidApp:testDebugUnitTest -Pfe21LiveMedications=true --tests '*LiveMedicationFlowTest'
```

## Test kontraktu LIVE dla kasetek (FE-21)

Uruchom lokalny backend Mateusza z osobną testową bazą MySQL pod adresem `http://127.0.0.1:8080`, następnie wykonaj poniższe polecenie z katalogu głównego frontendu. Wystarczy Python 3. Każde uruchomienie tworzy w bazie nowe fikcyjne konto, model z dwiema przegródkami i dwa przypisania tego modelu. Te rekordy pozostają w bazie po teście. [Uruchomienie Spring i MySQL](https://github.com/Matt1479/medication-organizer/blob/0ae3165580b2dd3a3ccd25b50b27422090689a36/README.md#getting-started)

```bash
python3 scripts/smoke_live_organizers.py
```

Test sprawdza rejestrację, logowanie i odpowiedź `401` przy odczycie bez JWT. Porównuje identyfikatory i układ przegródek zwracane przez listę katalogową, wyszukiwanie po kodzie produktu lub QR oraz odczyt po ID modelu z przypisania. Dla znanego kodu oczekuje pojedynczego obiektu, dla nieznanego kodu `404`, przy powtórzonym modelu `409`, a przy przypisaniu z ID modelu równym zero `400`.

Test ustawia pierwszą kasetkę jako domyślną, przenosi wybór na drugą i na końcu go czyści. Po każdym kroku odczytuje `GET /api/user-organizers/me` i sprawdza stan obu przypisań. Wynik `OK` oznacza, że cały scenariusz przeszedł. [Sprawdzona wersja backendu `0ae3165`](https://github.com/Matt1479/medication-organizer/commit/0ae3165580b2dd3a3ccd25b50b27422090689a36)

## Praca nad zadaniami

Utwórz osobną gałąź z aktualnego `origin/codex/mvp-frontend` dla każdego issue i wybierz `codex/mvp-frontend` jako bazę PR. W PR opisz efekt, wykonane sprawdzenia i zależności. GitHub Actions buduje APK, uruchamia testy Androida i kompiluje aplikację na symulator iOS dla PR oraz po pushu na gałąź integracyjną.

Wspólna nawigacja zaczyna się w `App()` w `composeApp/src/commonMain`. Elementy dostępnego UI z `core/ui` można wykorzystać w kolejnych ekranach. [Architektura frontendu](docs/architecture.md) · [Zasady pracy dla zespołu, Codexa i Claude’a](docs/working-agreement.md)
