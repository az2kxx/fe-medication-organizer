# Architektura frontendu

Frontend EL COMP to aplikacja mobilna Kotlin Multiplatform z interfejsem Compose Multiplatform dla Androida i iOS. Obie platformy korzystają ze wspólnego powitania, ekranu Dzisiaj i dolnej nawigacji. [FE-04](https://github.com/az2kxx/fe-medication-organizer/issues/4)

## Moduły i źródła

| Katalog | Odpowiedzialność |
| --- | --- |
| `composeApp/src/commonMain/` | Wspólny ekran, stan UI, logika i interfejsy repozytoriów. Kod Kotlin używa pakietu bazowego `com.elcomp.medicationorganizer`. |
| `composeApp/src/androidMain/` | Implementacje wspólnych interfejsów zależne od Androida. |
| `composeApp/src/iosMain/` | Implementacje wspólnych interfejsów zależne od iOS i punkt wejścia dla hosta SwiftUI. |
| `androidApp/` | Host Androida, manifest i aktywność startowa, która wyświetla wspólne UI. |
| `iosApp/` | Host SwiftUI i projekt Xcode, który osadza framework Kotlin. |

Punkt wejścia do wspólnego UI znajduje się w pakiecie `app`. Przy kolejnych zadaniach dodawajcie pakiety, gdy pojawi się kod, który do nich należy. `app` scala zależności i zawiera nawigację. `core/ui` gromadzi współdzielone komponenty i motyw. `core/network` zawiera wspólną konfigurację transportu, autoryzacji i obsługi błędów. `core/demo` przechowuje fikcyjne dane i stan demonstracyjny.

Powitanie w `MOCK` pozwala zalogować fikcyjne konto skrótem **Wypróbuj demo** lub przejść do formularzy konta. W `LIVE` **Zacznij** otwiera logowanie. Po zalogowaniu dolne zakładki prowadzą do Dzisiaj, Kasetki, Leków i Historii. Przygotowanie, zarządzanie przypisaniami i wybór modelu są podstronami Kasetki. Wybór prowadzi przez katalog, szczegóły modelu i formularz przypisania. Ustawienia otwiera się z Dzisiaj. Preferencje konta są dostępne w obu trybach. W `MOCK` ustawienia udostępniają również profil. Wylogowanie działa w obu trybach. [FE-07](https://github.com/az2kxx/fe-medication-organizer/issues/7) · [FE-09](https://github.com/az2kxx/fe-medication-organizer/issues/9)

Wspólne komponenty w `core/ui` obsługują pola z błędami, blokadę ponownego wysłania formularza podczas zapisu, a także stany ładowania, pustej listy i błędu z akcją ponowienia. Tekst i semantyka nadają znaczenie statusom, a ikony wspierają ich odczyt. Napisy oraz etykiety dostępności są w zasobach Compose z wersjami PL i EN.

Kod każdej funkcji trzymajcie pod `features/<feature>/`. `presentation` zawiera ekrany, ViewModele i stan UI. `domain` zawiera modele używane przez aplikację i interfejsy repozytoriów. `data` mapuje DTO i implementuje repozytoria. Aparat, powiadomienia oraz bezpieczny zapis tokenu trafiają do kodu platformowego, gdy dana funkcja ich potrzebuje.

## Dane i praca równoległa

Ekran przekazuje zdarzenia do ViewModelu i renderuje stan UI. ViewModel korzysta z interfejsu repozytorium, a warstwa `data` dostarcza jego implementację. Host wybiera `ApiSettings` przy starcie i tworzy `AppServices`. Ta sama implementacja repozytorium rejestracji i logowania używa wspólnego klienta Ktor w obu trybach.

Rejestracja i logowanie używają DTO zgodnych z kodem backendu. W `MOCK` na żądania odpowiada Ktor `MockEngine`, a `LIVE` kieruje je do skonfigurowanego adresu API. Robocze operacje profilu, preferencji, leków, planu, przygotowania i historii korzystają ze wspólnego stanu demo w `MOCK`. [Kontrakt API](api-contract.md)

Uzgodnijcie interfejs repozytorium przed równoległą implementacją UI i transportu. Podłączcie kolejne ekrany do jednej instancji `AppServices`, aby ponowny odczyt planu po zmianie leku lub historii po potwierdzeniu dawki pokazywał aktualny stan demo.

Komendy uruchomienia i wymagane SDK są w README. [Uruchomienie projektu](../README.md)

## Profil i dostępność

`SignedInApp` wczytuje preferencje z `services.preferences` po zalogowaniu i po przywróceniu sesji. `ProfileRepository` zapewnia edycję nazwy wyświetlanej w MOCK. Ustawienia LIVE wczytują się niezależnie od profilu. Formularz pokazuje aktualną skalę konta, także wartości pomiędzy stopniami do wyboru. W LIVE użytkownik może wybrać 100–300% co 25 punktów procentowych. Wspólny motyw skaluje typografię i stosuje wybrany kontrast. Tryb uproszczony pokazuje na Dzisiaj akcję otwarcia kasetki oraz najbliższą dawkę w MOCK lub informację o dostępności planu w LIVE.

`DemoPreferencesStore` trzyma jeden rekord preferencji wbudowanego konta demo. Android używa prywatnych `SharedPreferences`, a iOS `UserDefaults` aplikacji. Zmiany nazwy i konta utworzone w demo są dostępne w pamięci tej samej instancji `AppServices`. Ustawienia języka, strefy czasowej, dźwięku i wibracji pozostają lokalne lub systemowe. [FE-06](https://github.com/az2kxx/fe-medication-organizer/issues/6)

Zapis preferencji należy do zalogowanej części aplikacji. Wyjście z Ustawień zachowuje zapis i późniejszą aktualizację stanu konta. Po powrocie formularz pozostaje zablokowany do końca operacji. LIVE zapisuje poszczególne pola oddzielnymi żądaniami. Po błędzie zapisu aplikacja ponownie odczytuje ustawienia z serwera. Jeśli wszystkie edytowane pola mają żądane wartości, ekran potwierdza zapis. Jeśli choć jedno pole się różni, ekran pokazuje wartości z serwera i komunikat o błędzie. Gdy odczyt również się nie powiedzie, ekran udostępnia ponowienie przed kolejną edycją. Odpowiedzi zapisu profilu i preferencji są scalane z bieżącym stanem konta, aby równoległe zmiany zachowywały pozostałe dane.

## Edytor harmonogramu FE-12

`features/schedules` zawiera wydzielony edytor oraz niezależny model formularza z walidacją. `ScheduleEditor` przyjmuje `medicationId`, opcjonalny początkowy `ReplaceSchedule`, `onSave: suspend (Long, ReplaceSchedule) -> Unit`, `onSaved`, `onCancel` i opcjonalną flagę `isSaving`. Początkowy harmonogram jest pełnym snapshotem edytowanej reguły; nowy formularz zaczyna z pustymi datami i dniami. Edytor zachowuje wszystkie wiersze i wybory przy odtworzeniu stanu Compose. Zmiana ID leku lub początkowego harmonogramu tworzy nowy stan edytora.

Zapis przekazuje kompletny, zwalidowany payload jednokrotnie. Pola, dodawanie/usuwanie godzin i anulowanie są zablokowane na czas zapisu. Błąd `ApiException` pozostawia formularz do ponowienia; `onSaved` jest wywoływany po sukcesie. Pory dnia wybiera użytkownik, łącznie z brakiem przypisanej pory. Klient nie wyznacza pory z godziny ani nie przypisuje samodzielnie przegródek. [Walidacja i roboczy kontrakt](api-contract.md#zastąpienie-harmonogramu-put-apimedications12schedule)

`AppNavigation` łączy listę leków, szczegóły, edycję i statusy z osobnym ekranem harmonogramu. Edytor dostaje ograniczoną wysokość i sam przewija zawartość. Wybrany lek, przypisanie kasetki i formularz zachowują stan przy rekreacji aktywności. Początkowy snapshot reguły pozostaje stabilny podczas edycji, również gdy zapis publikuje zdarzenie zmiany danych.

`MutationRunner` należy do zalogowanej nawigacji. Przejęty zapis kończy się po opuszczeniu formularza, a flaga `busy` blokuje kolejne mutacje w nowo otwartym formularzu. `demoRevision` odświeża listę i szczegóły po udanej mutacji; błędne żądania i odczyty nie publikują zmiany. Zapis harmonogramu wywołuje `DemoRepository.replaceSchedule` z wybranym `UserOrganizer.id`, po sukcesie wraca do szczegółów i ponownie odczytuje plan. Podgląd pokazuje wyłącznie dawki tego leku, przez siedem dni od późniejszej z dat: lokalnego dzisiaj i początku najnowszej reguły, z uwzględnieniem dat leku i końca harmonogramu. Odczyt i etykieta zakresu korzystają z tej samej daty przechwyconej dla ładowania; zmiana lokalnej daty przy ponownej kompozycji powoduje ponowny odczyt. Zakończona reguła pokazuje pusty bieżący zakres. Nie zastępuje pełnego ekranu Dzisiaj z FE-13.

Pełne szczegóły leku oraz statusy pochodzą z repozytorium. Edycja zachowuje dokładną liczbę dziesiętną dawki, a PATCH jawnie wysyła również wyczyszczone pola opcjonalne. Zawieszenie/dezaktywacja usuwa oczekujące dawki zgodnie z polityką MOCK z #34; zarejestrowane dawki i historia nie są przepisywane. Przypisanie kasetki jest wersjonowane razem z harmonogramem, więc przeniesienie przyszłych reguł nie przenosi wstecz wcześniejszych dawek. Klient pokazuje neutralny brak przegródki zamiast tworzyć mapowanie. Pozostałe ekrany MVP zachowują własne tickety.

## Potwierdzenie pojedynczej dawki FE-14

Ekran Dzisiaj i plan po wybraniu „Dzisiaj” śledzą lokalną datę urządzenia także po północy, zmianie strefy lub wznowieniu aplikacji. Ręcznie wybrany dzień pozostaje wybrany. Ekran Dzisiaj otwiera formularz dla najbliższej oczekującej dawki. W planie dnia i tygodnia użytkownik może wybrać dowolną oczekującą dawkę. Nawigacja zachowuje jej ID i dane z wybranego wiersza przez cały zapis. Po zamknięciu formularza użytkownik wraca do miejsca, z którego go otworzył. Zapis w sesji MOCK aktualizuje `demoRevision`, więc plan i Historia odczytują bieżące statusy. [Plan FE-13](https://github.com/az2kxx/fe-medication-organizer/issues/13)

Użytkownik wybiera „Przyjęto” lub „Pominięto” i oddzielnie zatwierdza zapis. Domyślny czas pochodzi z urządzenia w chwili otwarcia formularza. Przy edycji formularz odrzuca nieistniejącą lub niejednoznaczną godzinę lokalną. Każdy zapis dotyczy jednego ID wystąpienia. Po odtworzeniu formularza podczas zapisu można sprawdzić status dawki. Formularz zachowuje datę, godzinę i notatkę. [Roboczy kontrakt i przykłady](api-contract.md#zapis-deklaracji-post-apidose-occurrences50intake)

## Historia dawek FE-15

Zakładka Historia odczytuje dane wszystkich kasetek bieżącej sesji MOCK. Wiersz reprezentuje jedno wystąpienie dawki. Pokazuje zapisaną w nim nazwę, ilość, jednostkę i planowany termin. Deklaracja użytkownika dodaje czas zdarzenia, jeśli go podano, czas zapisu i opcjonalną notatkę. Czasy deklaracji mają oznaczenie UTC. Po udanym zapisie `demoRevision` odświeża otwartą historię.

Historia domyślnie pokazuje ostatnie siedem dni według lokalnej daty urządzenia. Po zgłoszeniu dawki z planu zakres przy pierwszym wejściu kończy się jej planowaną datą. Użytkownik może zmienić okres ręcznie lub wrócić do ostatnich siedmiu dni. Odczyt zachowuje dane obowiązujące przed dniem symulacji, również przy pierwszym otwarciu danego okresu po edycji leku. Od dnia symulacji oczekujące dawki mogą ulec przeliczeniu. Zgłoszone dawki zachowują dane także po dezaktywacji leku lub usunięciu przypisania kasetki. [Roboczy kontrakt historii](api-contract.md#historia-dawek-w-mock)

## Przygotowanie kasetki FE-16 i FE-17

`features/preparation` zawiera ekran startu i wznowienia przygotowania dla wybranego przypisania. `PreparationContent` przyjmuje przypisanie, repozytorium demo, operację zapisu z `MutationRunner` nawigacji i `demoRevision`. Start należy do zalogowanej nawigacji, więc wyjście z ekranu go nie przerywa. Wynik każdej próby, także `409` i utraconej odpowiedzi, jest ustalany ponownym odczytem bieżącej sesji. Potwierdzony start i **Wznów przygotowanie** otwierają kreator z FE-17. [FE-16](https://github.com/az2kxx/fe-medication-organizer/issues/16)

`PreparationWizard` prowadzi przez przegródki sesji w kolejności `positionIndex`. Każdy krok pokazuje nazwę przegródki, stan i dawki z planu na okres sesji. Przegródka z dawkami może być tylko `PREPARED`, a bez dawek tylko świadomie `INTENTIONALLY_EMPTY`. Zapis każdej zmiany zastępuje lokalny stan odpowiedzią serwera, a wznowienie odczytuje postęp z konta. Zakończenie jest możliwe dopiero bez `UNCHECKED`, ale rozstrzyga serwer: `409` ponownie odczytuje sesję i wraca do pierwszej niesprawdzonej przegródki. Dawki bez fizycznej przegródki są pokazane w podsumowaniu jako „Poza kasetką” i nie blokują gotowości, zgodnie z decyzją w [FE-17](https://github.com/az2kxx/fe-medication-organizer/issues/17#issuecomment-7228895735). Kreator nie zapisuje deklaracji przyjęcia.

## Lokalne przypomnienia FE-18

Przypomnienia powstają na telefonie z planu i ustawień klienta. Backend nie ma endpointu wysyłki. `core/reminders` zawiera czysty `planReminders` oraz `ReminderPlatform` z implementacjami Android i iOS. `ReminderSyncEffect` w zalogowanej części aplikacji planuje wszystko od nowa przy starcie, powrocie na pierwszy plan, zmianie `demoRevision` (plan, status leku, intake, przygotowanie) i zmianie ustawień. Zakończenie sesji (wylogowanie, wygaśnięcie, odrzucony token) usuwa zaplanowane przypomnienia oraz te, które telefon już wyświetlił. Zimny start bez sesji ich nie usuwa, a kolejne logowanie zastępuje cały zestaw.

- **Identyfikatory:** `dose-{doseOccurrenceId}` i `prep-{userOrganizerId}`. `replaceAll` anuluje ID spoza nowego zbioru, a ponowne zaplanowanie tego samego ID zastępuje poprzednie, więc nie ma duplikatów. Powiadomienie dawki niesie `doseOccurrenceId` i `userOrganizerId` dla FE-19: na Androidzie jako extras intencji startowej, na iOS w `userInfo`.
- **Horyzont:** oczekujące dawki od dziś na 7 dni, najwyżej 60 przypomnień łącznie, bo iOS trzyma 64 oczekujące powiadomienia. Bez otwarcia aplikacji przez tydzień przypomnienia się kończą, o czym informują Ustawienia.
- **Przypomnienie o przygotowaniu:** wybrany dzień tygodnia i godzina, zapisane lokalnie. Termin to ostatni taki dzień przed końcem okresu gotowej (`READY`) kasetki, a bez niej najbliższy taki dzień.
- **Android:** `AlarmManager.setExactAndAllowWhileIdle` z `USE_EXACT_ALARM` (API 33+) lub `SCHEDULE_EXACT_ALARM` (API 31–32). Gdy system nie pozwala na dokładny alarm, zostaje `setAndAllowWhileIdle` i ostrzeżenie w Ustawieniach. `ReminderAlarmReceiver` pokazuje powiadomienie z zapisanej lokalnie specyfikacji. `ReminderRestoreReceiver` odtwarza alarmy po `BOOT_COMPLETED`, aktualizacji, `TIME_SET`, `TIMEZONE_CHANGED` i zmianie zgody na dokładne alarmy. Każdy alarm jest przeliczany z lokalnej daty i godziny w bieżącej strefie.
- **iOS:** `UNCalendarNotificationTrigger` z lokalnymi składnikami daty. System sam przelicza zmianę strefy i pamięta powiadomienia po restarcie. Bez delegata `UNUserNotificationCenter` powiadomienie nie pokazuje się, gdy aplikacja jest na pierwszym planie. Obsługę dotknięcia i prezentację na pierwszym planie dodaje FE-19.
- **Zgoda:** aplikacja nie pyta o nią przy starcie, tylko po włączeniu przypomnień w Ustawieniach. Odmowę i wyłączenie w systemie pokazuje czytelny stan z przejściem do ustawień telefonu.
- **LIVE:** do czasu tras planu w backendzie nic nie jest planowane.

## Obsługa sesji

Rejestracja tworzy konto i kieruje do logowania z uzupełnionym adresem e-mail. Dopiero logowanie otwiera sesję. Klient wylicza jej wygaśnięcie z `expiresInSeconds` i dodaje `Authorization: Bearer` do żądań wymagających sesji. W trybie `MOCK` fikcyjny token trafia wyłącznie do lokalnego transportu.

`MOCK` przechowuje sesję w pamięci. `LIVE` zapisuje token, czas wygaśnięcia i adres API. Android szyfruje rekord kluczem z Android Keystore i trzyma go w katalogu pomijanym przez kopie zapasowe. iOS zapisuje go w Keychain jako dane dostępne na odblokowanym urządzeniu. Aplikacja przywraca ważną sesję dla tego samego adresu API.

Wylogowanie, wygaśnięcie i odpowiedź `401` z chronionej trasy kończą sesję. Interfejs wraca do logowania i usuwa dane poprzedniej sesji z widoku. Błędne hasło na ekranie logowania pokazuje komunikat w formularzu. Kolejna sesja zaczyna się od ponownego logowania i odczytu danych bieżącego konta. [Kontrakt API](api-contract.md)

Planowanie lokalnych powiadomień należy do FE-18. Integracja powinna anulować powiadomienia bieżącego użytkownika po zakończeniu jego sesji. [FE-18](https://github.com/az2kxx/fe-medication-organizer/issues/18)
