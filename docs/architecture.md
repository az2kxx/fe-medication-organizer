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

Powitanie w `MOCK` pozwala zalogować fikcyjne konto skrótem **Wypróbuj demo** lub przejść do formularzy konta. W `LIVE` **Zacznij** otwiera logowanie. Po zalogowaniu dolne zakładki prowadzą do Dzisiaj, Kasetki, Leków i Historii. Przygotowanie, zarządzanie przypisaniami i wybór modelu są podstronami Kasetki. Wybór prowadzi przez katalog, szczegóły modelu i formularz przypisania. Ustawienia otwiera się z Dzisiaj. W `MOCK` pokazują profil i preferencje zalogowanego konta. Wylogowanie działa w obu trybach. [FE-07](https://github.com/az2kxx/fe-medication-organizer/issues/7) · [FE-09](https://github.com/az2kxx/fe-medication-organizer/issues/9)

Wspólne komponenty w `core/ui` obsługują pola z błędami, blokadę ponownego wysłania formularza podczas zapisu, a także stany ładowania, pustej listy i błędu z akcją ponowienia. Tekst i semantyka nadają znaczenie statusom, a ikony wspierają ich odczyt. Napisy oraz etykiety dostępności są w zasobach Compose z wersjami PL i EN.

Kod każdej funkcji trzymajcie pod `features/<feature>/`. `presentation` zawiera ekrany, ViewModele i stan UI. `domain` zawiera modele używane przez aplikację i interfejsy repozytoriów. `data` mapuje DTO i implementuje repozytoria. Aparat, powiadomienia oraz bezpieczny zapis tokenu trafiają do kodu platformowego, gdy dana funkcja ich potrzebuje.

## Dane i praca równoległa

Ekran przekazuje zdarzenia do ViewModelu i renderuje stan UI. ViewModel korzysta z interfejsu repozytorium, a warstwa `data` dostarcza jego implementację. Host wybiera `ApiSettings` przy starcie i tworzy `AppServices`. Ta sama implementacja repozytorium rejestracji i logowania używa wspólnego klienta Ktor w obu trybach.

Rejestracja i logowanie używają DTO zgodnych z kodem backendu. W `MOCK` na żądania odpowiada Ktor `MockEngine`, a `LIVE` kieruje je do skonfigurowanego adresu API. Robocze operacje profilu, preferencji, leków, planu, przygotowania i historii korzystają ze wspólnego stanu demo w `MOCK`. [Kontrakt API](api-contract.md)

Uzgodnijcie interfejs repozytorium przed równoległą implementacją UI i transportu. Podłączcie kolejne ekrany do jednej instancji `AppServices`, aby ponowny odczyt planu po zmianie leku lub historii po potwierdzeniu dawki pokazywał aktualny stan demo.

Komendy uruchomienia i wymagane SDK są w README. [Uruchomienie projektu](../README.md)

## Profil i dostępność

`ProfileRepository` korzysta z roboczych tras chronionych sesją. Formularz zmienia wyłącznie nazwę wyświetlaną. Zapis preferencji przesyła razem tryb uproszczony, skalę tekstu i wysoki kontrast. Wspólny motyw stosuje kontrast i mnożnik typografii aplikacji, a system nadal przelicza jednostki tekstu zgodnie ze swoją skalą. Tryb uproszczony na ekranie Dzisiaj skupia widok na dawce z planu i głównej akcji do kasetki.

`DemoPreferencesStore` trzyma jeden rekord preferencji wbudowanego konta demo. Android używa prywatnych `SharedPreferences`, a iOS `UserDefaults` aplikacji. Zmiany nazwy i konta utworzone w demo są dostępne w pamięci tej samej instancji `AppServices`. Ustawienia języka, strefy czasowej, dźwięku i wibracji pozostają lokalne lub systemowe. [FE-06](https://github.com/az2kxx/fe-medication-organizer/issues/6)

Zapis preferencji należy do zalogowanej części aplikacji. Wyjście z Ustawień nie anuluje zapisu ani aktualizacji wspólnego stanu konta. Po powrocie formularz pozostaje zablokowany do zakończenia operacji. Odpowiedzi zapisu profilu i preferencji są scalane z bieżącym stanem konta, aby równoległe zmiany nie nadpisywały pozostałych danych.

## Edytor harmonogramu FE-12

`features/schedules` zawiera wydzielony edytor oraz niezależny model formularza z walidacją. `ScheduleEditor` przyjmuje `medicationId`, opcjonalny początkowy `ReplaceSchedule`, `onSave: suspend (Long, ReplaceSchedule) -> Unit`, `onSaved`, `onCancel` i opcjonalną flagę `isSaving`. Początkowy harmonogram jest pełnym snapshotem edytowanej reguły; nowy formularz zaczyna z pustymi datami i dniami. Edytor zachowuje wszystkie wiersze i wybory przy odtworzeniu stanu Compose. Zmiana ID leku lub początkowego harmonogramu tworzy nowy stan edytora.

Zapis przekazuje kompletny, zwalidowany payload jednokrotnie. Pola, dodawanie/usuwanie godzin i anulowanie są zablokowane na czas zapisu. Błąd `ApiException` pozostawia formularz do ponowienia; `onSaved` jest wywoływany po sukcesie. Pory dnia wybiera użytkownik, łącznie z brakiem przypisanej pory. Klient nie wyznacza pory z godziny ani nie przypisuje samodzielnie przegródek. [Walidacja i roboczy kontrakt](api-contract.md#zastąpienie-harmonogramu-put-apimedications12schedule)

`AppNavigation` łączy listę leków, szczegóły, edycję i statusy z osobnym ekranem harmonogramu. Edytor dostaje ograniczoną wysokość i sam przewija zawartość. Wybrany lek, przypisanie kasetki i formularz zachowują stan przy rekreacji aktywności. Początkowy snapshot reguły pozostaje stabilny podczas edycji, również gdy zapis publikuje zdarzenie zmiany danych.

`MutationRunner` należy do zalogowanej nawigacji. Przejęty zapis kończy się po opuszczeniu formularza, a flaga `busy` blokuje kolejne mutacje w nowo otwartym formularzu. `demoRevision` odświeża listę i szczegóły po udanej mutacji; błędne żądania i odczyty nie publikują zmiany. Zapis harmonogramu wywołuje `DemoRepository.replaceSchedule` z wybranym `UserOrganizer.id`, po sukcesie wraca do szczegółów i ponownie odczytuje plan. Podgląd pokazuje wyłącznie dawki tego leku, przez siedem dni od późniejszej z dat: lokalnego dzisiaj i początku najnowszej reguły, z uwzględnieniem dat leku i końca harmonogramu. Odczyt i etykieta zakresu korzystają z tej samej daty przechwyconej dla ładowania; zmiana lokalnej daty przy ponownej kompozycji powoduje ponowny odczyt. Zakończona reguła pokazuje pusty bieżący zakres. Nie zastępuje pełnego ekranu Dzisiaj z FE-13.

Pełne szczegóły leku oraz statusy pochodzą z repozytorium. Edycja zachowuje dokładną liczbę dziesiętną dawki, a PATCH jawnie wysyła również wyczyszczone pola opcjonalne. Zawieszenie/dezaktywacja usuwa oczekujące dawki zgodnie z polityką MOCK z #34; zarejestrowane dawki i historia nie są przepisywane. Przypisanie kasetki jest wersjonowane razem z harmonogramem, więc przeniesienie przyszłych reguł nie przenosi wstecz wcześniejszych dawek. Klient pokazuje neutralny brak przegródki zamiast tworzyć mapowanie. Pozostałe ekrany MVP zachowują własne tickety.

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
