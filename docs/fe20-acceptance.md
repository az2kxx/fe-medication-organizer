# Odbiór MOCK przed FE-20

[FE-20](https://github.com/az2kxx/fe-medication-organizer/issues/20) obejmuje też funkcje, które czekają na integrację. Poniższe testy dotyczą dostępnego zakresu MVP. Do przebiegu nie potrzeba serwera ani Dockera.

## Automaty

Przygotuj [środowisko projektu](../README.md#środowisko). Uruchom z katalogu głównego repozytorium.

```sh
./gradlew :androidApp:assembleDebug :androidApp:testDebugUnitTest :composeApp:testAndroidHostTest
```

- `MockAcceptanceTest` używa repozytoriów aplikacji w scenariuszu `EMPTY`. Dla 1×4 i 7×3 rejestruje konto, loguje, wyszukuje model po kodzie produktu, tworzy przypisanie, dwa fikcyjne leki i harmonogramy na poniedziałek 2 listopada 2026. Obie dawki trafiają do porannej przegródki. Test sprawdza blokadę niepełnego przygotowania, ponowny odczyt postępu, potwierdzanie pustych przegródek i gotowość bez zgłoszenia dawki. Po zgłoszeniu przyjęcia pierwszej dawki odrzuca duplikat, zapisuje pominięcie drugiej i porównuje plan z historią.
- `IntakeHistoryFlowTest` sprawdza semantykę zakładki, nagłówka i pól, dostęp do przycisku po przewinięciu oraz korektę dat na ekranie 320×470 dp przy systemowej skali 200%. Przed poprawką komunikat pojawiał się osobno, a błędne pole nie miało informacji o błędzie. Teraz pole korzysta z komunikatu wspólnego komponentu `AppTextField`.
- Wznowienie kreatora przez UI sprawdza `PreparationWizardTest`. `MainActivityTest` obejmuje zapis preferencji i blokadę podwójnego wysłania, a `ApiTransportTest` awarię sieci. Testy Androida działają na JVM, w tym testy UI w Robolectric.

W Xcode wybierz schemat **iosApp**, symulator iPhone 17 Pro i **Product → Test**. Z terminala wykonaj poniższe polecenie. Zmień nazwę urządzenia i wersję systemu, jeśli używasz innego symulatora. Audyt wymaga iOS 17 lub nowszego dla celu testowego. Aplikacja nadal obsługuje iOS 16.

```sh
xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -configuration Debug \
  -destination 'platform=iOS Simulator,name=iPhone 17 Pro,OS=26.2' \
  -parallel-testing-enabled NO test
```

`AcceptanceTests` uruchamia MOCK w dwóch konfiguracjach. Angielska używa 100%, polska 200%, wysokiego kontrastu i trybu uproszczonego. Parametry obowiązują tylko dla danego uruchomienia. Testy sprawdzają etykiety, wybraną zakładkę, zmianę zakresu Historii oraz przejście do poprzedniego dnia i powrót na dziś. W Ustawieniach sprawdzają stany przełączników i wybór skali, przewijają do przycisku wylogowania i wracają do logowania. Audyt Xcode obejmuje opisy, cechy elementów, obszary dotyku, przycinanie tekstu i kontrast w widocznej części powitania, Dzisiaj, Historii, edytora zakresu dat, planu i Ustawień.

## Odbiór ręczny na urządzeniach

Zapisz platformę, wersję systemu, język i skalę. Do prób użyj fikcyjnych danych. W MOCK wylogowanie przywraca początkowe przypisania, leki, przygotowanie i historię. Do testu wznowienia wyjdź z kreatora bez wylogowania. Ustawienia dostępności wbudowanego konta pozostają na urządzeniu.

- [ ] Z TalkBack na Androidzie i VoiceOver na iOS przejdź od powitania do Historii. Potwierdź kolejność fokusu, odczyt wybranej zakładki i zakresu. Wpisz 2026-02-30 w polu początkowym i zatwierdź. Po powrocie do pola sprawdź odczyt błędu. Popraw datę i sprawdź, czy błąd zniknął.
- [ ] Włącz wysoki kontrast, tryb uproszczony i 200%. Sprawdź przewijanie, widoczność przycisków po otwarciu klawiatury oraz rozróżnienie statusów bez polegania na kolorze.
- [ ] Wybierz kasetkę ręcznie, dodaj dwa leki na tę samą porę, przerwij przygotowanie po pierwszej przegródce i wznów je. Po ukończeniu sprawdź, że oba wpisy czekają na zgłoszenie. Zgłoś jeden jako przyjęty, drugi jako pominięty. Porównaj plan z Historią.
- [ ] Po integracji FE-08, FE-18 i FE-19 sprawdź aparat i odmowę dostępu, ręczny wybór awaryjny, dostarczenie powiadomienia i „Później”. Opóźniona akcja po przyjęciu lub pominięciu nie powinna przywracać alarmu.

Automaty nie potwierdzają kolejności wypowiedzi czytnika ani fizycznego działania aparatu i powiadomień. Do zamknięcia FE-20 zapisz wyniki tych prób w zgłoszeniu.
