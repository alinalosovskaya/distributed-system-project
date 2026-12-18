# Distributed Messaging Framework
Celem projektu jest stworzenie prototypu rozproszonego systemu przesyłania wiadomości między aplikacjami.

## Planowane funkcje
1. Adresowanie 1–n – nadawca będzie mógł wysłać jedną wiadomość do wielu odbiorców.
2. Architektura peer-to-peer – węzły będą równorzędne i będą samodzielnie obsługiwać komunikację.
3. Transport oparty na IP i transport bez IP – wspólny interfejs pozwoli korzystać z obu rodzajów transportu.
4. Priorytety wiadomości – priorytet będzie wpływał na kolejność wysyłania wiadomości oczekujących w kolejce.
5. Wiadomości o potencjalnie nieograniczonym rozmiarze – dane będą przesyłane w częściach.
6. Niezależność od języka programowania – klienta będzie można napisać w dowolnym języku obsługującym TCP i JSON.

## Planowane technologie
1. Java – implementacja głównej części systemu.
2. TCP – pierwszy transport oparty na IP, z wykorzystaniem klas `ServerSocket` i `Socket`.
3. JSON – format komunikatów wymienianych między klientem a systemem.

## Etapy realizacji
1. Zrealizowano podstawową komunikację między jednym serwerem a jednym klientem. Serwer obsługiwał klientów sekwencyjnie, odczytywał JSON zapisany w jednej linii i odsyłał go do klienta.
2. Dodano serwer współbieżny – każde połączenie klienta jest obsługiwane w osobnym wątku.
3. Zaplanowano komunikację między równorzędnymi węzłami systemu.
4. Dodano parsowanie JSON z użyciem biblioteki Jackson oraz obsługę wieloliniowych komunikatów.
5. Dodano przesyłanie wielu wiadomości przez jedno połączenie TCP. Liczbę wiadomości określa parametr uruchomienia klienta.
6. Dodano sprawdzanie zgodności danych otrzymanej odpowiedzi z wysłanym komunikatem.
7. Dodano API klienta (`MsgApi`) oraz wynik wysyłania zawierający kod statusu i opis błędu.
8. Podzielono kod na moduły Maven: `common`, `api`, `daemon` i `examples`. Usunięto starą, pierwszą wersję `tcp-echo`.
9. Dodano klasę `Message` z polami `recipient` (adresat) i `payload` (dane). Pola są przesyłane w JSON między klientem a demonem, a API klienta nie udostępnia już surowego JSON.
10. Dodano konfigurację z pliku `.properties` (adres IP i numer portu), osobną dla demona i dla klienta. Ścieżka do pliku jest parametrem uruchomienia.
11. Dodano logowanie z użyciem `java.util.logging` – demon i każda instancja API klienta zapisują logi do osobnych plików.
12. Usunięto serwer sekwencyjny – pozostał wyłącznie serwer współbieżny.
13. Dodano przykładowych klientów `PingServer` (odsyła wiadomości do nadawców) i `ForwardServer` (przesyła wiadomości pod wskazany adres).
14. Dodano bufor wiadomości dla niezarejestrowanych adresatów – wiadomości czekają w demonie, aż adresat się zarejestruje.

## Ostatnie zmiany

**Zadanie 18 z backlogu:** dodano niezależną komunikację w obu kierunkach między klientem a demonem, bez żądania `Request.RECEIVE`.

**Zadanie 22 z backlogu:** dodano `receive(timeoutMillis)`, czyli ograniczenie czasu oczekiwania na wiadomość. Przekroczenie limitu nie zamyka połączenia.

**Zadanie 19 z backlogu:** dodano przykładowego klienta `PingServer`, który odsyła każdą wiadomość do jej nadawcy.

**Zadanie 20 z backlogu:** dodano przykładowego klienta `ForwardServer`, który przesyła każdą wiadomość pod jeden wskazany adres (parametr uruchomienia).

**Zadanie 21 z backlogu:** dodano bufor wiadomości dla niezarejestrowanych adresatów. Gdy adresat się zarejestruje, demon przenosi jego wiadomości z bufora do jego kolejki.

**Zadanie 23 z backlogu:** dodano własną domenę demona, tablicę routingu oraz pełne adresy `adres_lokalny@domena`.

**Zadanie 25 z backlogu:** dodano reguły routingu i kolejki dla zdalnych peerów. Transport tych kolejek przez TCP oraz connect/reconnect zostaną podłączone w zadaniu 24. Obecne testy zastępują połączenia między demonami transportem pamięciowym.

## Odbiór pakietów różnych typów w dowolnej kolejności

Każdy pakiet wysyłany przez TCP jest obiektem JSON `ProtocolPacket` z polem `type`
(`REGISTER`, `REGISTER_RESULT`, `MESSAGE`). Odbiorca zawsze odczytuje `ProtocolPacket` i dopiero po wartości
`type` decyduje, jak go obsłużyć, więc nie musi znać kolejności pakietów z góry. Konstruktor rekordu sprawdza,
czy zawartość odpowiada typowi. Alternatywą jest wbudowany w Jackson polimorfizm
(`@JsonTypeInfo` i `@JsonSubTypes`), ale obecne rozwiązanie jest prostsze i łatwiej je zweryfikować.

## Skład zespołu
1. Alina Lasouskaya
2. Tatiana Mikshta

## Wymagania

- JDK 17 lub nowszy.
- Apache Maven.
- Dostęp do internetu przy pierwszym pobieraniu zależności.

## Struktura kodu

Projekt jest wielomodułowym projektem Maven. Kod źródłowy znajduje się w `src/main/java/messaging` każdego modułu.

- `common` – klasy wspólne: `Message`, adres logiczny (`Address`), pakiety protokołu (`ProtocolPacket`, `RegistrationRequest`, `RegistrationResult`), generator adresów (`AddressGenerator`), odczytywanie i wysyłanie JSON (`JsonConnection`), konfiguracja (`Config`, `Peer`) oraz logowanie (`Logs`).
- `api` – API klienta (`MsgApi`): rejestracja adresu, wysyłanie i odbieranie wiadomości oraz wynik wysyłania (`SendResult`). Zależy od `common`.
- `daemon` – demon współbieżny (`MsgDaemon`), rejestr klientów (`ClientRegistry`), obsługa połączenia (`ClientHandler`), konfiguracja domen (`DaemonConfig`), routing (`MessageRouter`) oraz kolejki peerów (`PeerOutbox`). Kod produkcyjny zależy od `common`.
- `examples` – przykładowi klienci: `Client`, `SendClient`, `ReceiveClient`, `RegistrationClient`, `AsyncDemoClient`, `PingServer` i `ForwardServer`. Zależą od `api`.

Po rejestracji klienta demon ma dla jego połączenia dwa niezależne wątki:
jeden czyta pakiety od klienta, a drugi pobiera wiadomości z jego kolejki i wysyła je do klienta.
Każdy obiekt `MsgApi` uruchamia własny wątek odczytu, który stale odbiera pakiety i umieszcza
wiadomości w lokalnej kolejce aplikacji. `JsonConnection.send` synchronizuje zapisy,
żeby równoczesne wywołania nie przeplatały fragmentów JSON.

Pliki konfiguracyjne znajdują się w `daemon/config` (demon) oraz `examples/config` (klient).

## Protokół połączenia

Każdy obiekt JSON jest pakietem `ProtocolPacket` z polem `type`.
Odbiorca odczytuje pakiet, sprawdza jego typ i obsługuje odpowiednią zawartość.
Nie wybiera przed odczytem innej klasy na podstawie oczekiwanej kolejności JSON.
Kolejność wiadomości użytkowych nadal jest FIFO.

### Rejestracja klienta

Pierwszy pakiet klienta rejestruje jego adres:

```json
{"type":"REGISTER","registrationRequest":{"address":"alice"}}
```

Potwierdzenie demona:

```json
{"type":"REGISTER_RESULT","registrationResult":{"code":"OK","errorMessage":null,"address":"alice@dom1"}}
```

Możliwe kody odpowiedzi to `OK`, `INVALID_ADDRESS` i `ADDRESS_IN_USE`.
Adres może należeć tylko do jednego aktywnego klienta danego demona.
Adres statyczny może być podany jako część lokalna (`alice`) albo pełny adres (`alice@dom1`).
Demon dopisuje własną domenę do krótkiego adresu i zwraca pełny adres w potwierdzeniu.
Odrzuca adres pusty, zajęty, niepoprawny albo należący do obcej domeny.
Lokalna część nie musi mieć formatu UUID. Wielkość liter ma znaczenie w części lokalnej;
domeny są normalizowane do małych liter.

Wątek odczytu API rozpoznaje potwierdzenie po typie pakietu.
Konstruktor czeka na potwierdzenie przed udostępnieniem API aplikacji.
Odrzucenie rejestracji jest zgłaszane jako `IOException`.
Po wykryciu zamknięcia połączenia demon usuwa wpis z rejestru adresów.

### Asynchroniczne wiadomości

Ten sam format pakietu jest używany w obu kierunkach:

```json
{"type":"MESSAGE","message":{"sender":"alice@dom1","recipient":"bob@dom1","payload":"Cześć!"}}
```

- `sender` – ustawiany przez API i demona na zarejestrowany adres nadawcy.
- `recipient` – pełny adres adresata. API uzupełnia krótki adres domeną własnego demona.
- `payload` – przesyłane dane (na razie tekst).

Demon dodaje wiadomość do kolejki aktywnego adresata. Jego wątek wysyłania pobiera ją
z kolejki i przesyła natychmiast, bez żądania odbioru od klienta.
Jeżeli adresat nie jest zarejestrowany, wiadomość trafia do wspólnego bufora demona.
Gdy nowy klient rejestruje swój adres, demon przeszukuje bufor i przenosi do jego kolejki
wiadomości do niego adresowane (w kolejności ich nadania), a następnie je wysyła.
Bufor nie ma na razie ograniczenia rozmiaru ani czasu przechowywania.
Jeżeli podłączony klient się rozłącza, nieodebrane wiadomości z jego kolejki są usuwane i logowane.

`MsgApi.receive()` nie wysyła żadnego pakietu. Czeka na wiadomość w lokalnej kolejce API,
zasilanej przez wątek odczytu. Aplikacja może w tym samym czasie wywoływać `send`.
Przy powolnym odbiorcy blokowanie zapisu jego połączenia nie zatrzymuje odczytu danych
od tego klienta ani obsługi innych klientów.

`SendResult.Code.OK` oznacza zapisanie pakietu do połączenia TCP.
Nie jest potwierdzeniem odczytania wiadomości przez adresata.
Dostarczenie przez TCP działa obecnie pomiędzy klientami tego samego demona.
Wiadomości do znanych obcych domen trafiają do `PeerOutbox` i czekają na transport z zadania 24.

Klient w Javie operuje na obiektach:

```java
try (MsgApi api = new MsgApi(Path.of("examples/config/client.properties"))) {
        SendResult result = api.send(Message.to(api.address(), "Cześć!"));
        if (!result.isSuccess()) {
        throw new IOException(result.errorMessage());
        }

        Message received = api.receive();
        System.out.println(received.sender() + ": " + received.payload());
        }
```

### Odbiór z timeoutem

```java
try {
        Message received = api.receive(2000);
        System.out.println(received.payload());
        } catch (TimeoutException e) {
        System.out.println("Brak wiadomości w ciągu dwóch sekund.");
        }
```

`TimeoutException` pochodzi z `java.util.concurrent`.

- `receive()` czeka bez limitu czasu.
- `receive(timeoutMillis)` czeka najwyżej podaną liczbę milisekund.
- Zero sprawdza aktualny bufor bez czekania; wartość ujemna powoduje `IllegalArgumentException`.
- Brak wiadomości w zadanym czasie powoduje `TimeoutException`.
- Timeout nie zamyka połączenia. Można później ponownie odbierać i wysyłać.
- Przerwanie oczekującego wątku powoduje `InterruptedIOException` i zachowuje flagę przerwania.
- Zamknięcie API lub błąd połączenia budzi oczekujące wywołania, które otrzymują `IOException`.

Limit dotyczy oczekiwania na gotową wiadomość w kolejce aplikacji.
Nie przerywa parsera JSON ani odczytu części pakietu z TCP.
Wiadomości zbuforowane przed końcem strumienia można odebrać przed zgłoszeniem EOF.
Jawne `close()` zamyka sesję i usuwa nieodebrane wiadomości z bufora API.

## Adresy klientów

Adres klienta jest identyfikatorem logicznym. Adres IP i port w pliku konfiguracyjnym
określają demona, z którym łączy się API.

Konstruktor `new MsgApi(configFile)` generuje nowy UUID na czas danej sesji.
Konstruktor `new MsgApi(configFile, address)` rejestruje podany adres statyczny,
który można ponownie wykorzystać po zakończeniu poprzedniej sesji.
Oba warianty są dostępne również dla obiektu `Config` zamiast ścieżki do pliku.
Metoda `api.address()` zwraca pełny adres potwierdzony przez demona, np. `UUID@dom1`.
Klient nie musi przechowywać domeny w swoim pliku konfiguracyjnym.

Po kompilacji adres statyczny można przygotować bez uruchamiania demona:

```bash
java -cp common/target/classes messaging.common.AddressGenerator
```

Aby od razu wygenerować pełny adres statyczny dla danej domeny:

```bash
java -cp common/target/classes messaging.common.AddressGenerator dom1
```

Przykład użycia wcześniej zapisanego adresu:

```java
try (MsgApi api = new MsgApi(
        Path.of("examples/config/client.properties"),
        "d22e85ca-fce7-4edb-8564-bdd6759f2258")) {
        System.out.println(api.address());
        }
```

## Konfiguracja

Demon i klient korzystają z osobnych plików konfiguracyjnych (format `.properties`).
Ścieżka do pliku jest podawana jako pierwszy parametr uruchomienia.

| Parametr | Znaczenie | Wymagany |
|----------|-----------|----------|
| `host`   | Demon: adres IP, na którym nasłuchuje (`0.0.0.0` oznacza wszystkie interfejsy). Klient: adres IP demona, z którym się łączy. | tak |
| `port`   | Numer portu (1–65535). | tak |
| `logDir` | Katalog na pliki logów (domyślnie `logs`). | nie |
| `domain` | Tylko demon: jego unikalna domena, np. `dom1`. | tak, dla demona |
| `peerPort` | Tylko demon: osobny port dla połączeń innych demonów, różny od `port`. Listener zostanie dodany w zadaniu 24. | tak, dla demona |
| `route.<domena>` | Tylko demon: endpoint następnego peera, np. `route.dom3=127.0.0.1:6002`. Używamy portu peerów, a nie portu klientów. | nie |

Przykładowe pliki:

- `daemon/config/daemon.properties`
- `daemon/config/dom2.properties`, `daemon/config/dom3.properties`
- `examples/config/client.properties`
- `examples/config/client-dom2.properties`, `examples/config/client-dom3.properties`

Pliki są odczytywane jako UTF-8. Stara lista `peers` została zastąpiona wpisami `route.<domena>`.
Własna domena nie może występować w tablicy routingu. Kilka domen może wskazywać ten sam endpoint;
wtedy korzystają z jednej wspólnej kolejki peera. Konfiguracje przykładowe opisują trasę
między `dom1` i `dom3` przez `dom2`, z trasami również w kierunku odpowiedzi.

## Routing i buforowanie

`MessageRouter.route` jest wspólnym wejściem dla wiadomości od klientów i od innych demonów.
Wiadomość pochodząca od peera zachowuje pierwotnego nadawcę i końcowego adresata.

| Sytuacja | Działanie |
|---|---|
| Własna domena | Dostarczenie do lokalnej kolejki albo istniejącego bufora niezarejestrowanych klientów. |
| Znana obca domena, peer podłączony | Kolejka `PeerOutbox`; wątek transportu na bieżąco pobiera i wysyła wiadomości. |
| Znana obca domena, peer odłączony | Ta sama kolejka przechowuje wiadomości. Po połączeniu transport zaczyna je wysyłać w kolejności FIFO. |
| Nieznana obca domena | Usunięcie wiadomości i wpis w logu. |

Dodawanie do kolejki nie sprawdza flagi połączenia, dzięki czemu reconnect nie może spowodować
pominięcia wiadomości między sprawdzeniem stanu a zapisem do bufora.
W razie błędu wysyłania `PeerOutbox.forwardNext` przywraca wiadomość na początek kolejki.
Kolejki są przechowywane w pamięci, więc nie przetrwają restartu demona.

Kontrakt dla implementacji połączeń z zadania 24 znajduje się w [docs/peer-connections.md](docs/peer-connections.md).

## Logowanie

Demon i klient korzystają z pakietu `java.util.logging`.
Każde zdarzenie to jedna linia z datą i godziną, np.:

```
2026-12-01 13:01:51.104 INFO    Demon wystartował, nasłuchuje na 127.0.0.1:5000
```

Logowane są zarówno zdarzenia pozytywne (start, połączenie, zakończenie pracy, dodanie wiadomości do kolejki),
jak i błędy oraz ostrzeżenia (np. nieudane połączenie z demonem, wiadomość bez adresata,
wiadomość zapisana w buforze, bo adresat nie jest zarejestrowany, przeniesienie wiadomości z bufora, usunięcie nieodebranych wiadomości).

- Demon zapisuje logi do pliku `<logDir>/daemon-<port>.log` (oraz wypisuje je na konsolę).
- Każda instancja API klienta zapisuje logi do osobnego pliku `<logDir>/client-<pid>-<numer>.log`.

Pliki logów są zapisywane w UTF-8. Konsola systemu Windows może wyświetlać polskie znaki jako `?` –
w pliku są one poprawne.

## Kompilacja

Otwórz terminal w katalogu głównym repozytorium (tam, gdzie znajduje się główny plik `pom.xml`) i wykonaj:

```bash
mvn clean package dependency:copy-dependencies
```

Poprawne zakończenie kompilacji jest sygnalizowane komunikatem `BUILD SUCCESS`.
Ta wersja zmienia format pakietów JSON: demon i API trzeba zaktualizować razem.
Przed ponowną kompilacją należy zatrzymać uruchomionego demona i klientów (w systemie Windows
uruchomione procesy blokują pliki `.jar`).

## Uruchamianie

Polecenia należy wykonywać w katalogu głównym repozytorium.
Poniższe polecenia są przeznaczone dla macOS i Linux. W systemie Windows zamiast `:` w classpath należy użyć `;`.

### Demon

```bash
java -cp "daemon/target/classes:daemon/target/dependency/*" messaging.daemon.MsgDaemon daemon/config/daemon.properties
```

Aby zakończyć działanie demona, naciśnij `Ctrl+C`. Demon zapisze wtedy w logu informację o zakończeniu pracy.

### Demonstracja asynchronicznego odbioru i timeoutu

Przy działającym demonie, w drugim terminalu:

```bash
java -cp "examples/target/classes:examples/target/dependency/*" messaging.example.AsyncDemoClient examples/config/client.properties
```

Program tworzy dwóch klientów, uruchamia odbiór w obu, wysyła wiadomości w obu kierunkach,
sprawdza timeout pustej kolejki oraz ponowne odebranie wiadomości po timeoutcie.

Oczekiwane linie po wypisaniu adresów:

```text
A odebrał: Wiadomość od B
B odebrał: Wiadomość od A
Timeout po 1000 ms: brak wiadomości.
Po timeout: Połączenie nadal działa
```

### Klient wysyłający wiadomości do samego siebie

W osobnym terminalu, w tym samym katalogu, wykonaj:

```bash
java -cp "examples/target/classes:examples/target/dependency/*" messaging.example.Client examples/config/client.properties n adres
```

Zamiast `n` należy podać dodatnią liczbę całkowitą określającą liczbę wiadomości (domyślnie 1).
Ostatni parametr (`adres`) jest opcjonalny; bez niego klient używa adresu wygenerowanego na czas sesji.
Klient wysyła wiadomości na własny adres, odbiera je przez bufor API i sprawdza ich zgodność
(w kolejnych wiadomościach używane są różne dane `payload`, także ze znakami specjalnymi).

### Wymiana wiadomości między klientami

Terminal 1 (odbiorca o adresie `alice`):

```bash
java -cp "examples/target/classes:examples/target/dependency/*" messaging.example.ReceiveClient examples/config/client.properties alice
```

Terminal 2 (nadawca):

```bash
java -cp "examples/target/classes:examples/target/dependency/*" messaging.example.SendClient examples/config/client.properties alice "Cześć!"
```

W terminalu 1 pojawi się wiadomość wraz z adresem nadawcy. Jeśli adresat nie jest jeszcze zarejestrowany, wiadomość czeka
w buforze demona i zostanie dostarczona po rejestracji adresu (także gdy nadawca zdążył się już rozłączyć).

### Rejestracja adresu

```bash
java -cp "examples/target/classes:examples/target/dependency/*" messaging.example.RegistrationClient examples/config/client.properties adres
```

Klient rejestruje adres (opcjonalny parametr `adres`) i utrzymuje sesję do naciśnięcia Enter.

### Ping serwer

Klient, który odsyła każdą odebraną wiadomość do jej nadawcy. Przy działającym demonie:

```bash
java -cp "examples/target/classes:examples/target/dependency/*" messaging.example.PingServer examples/config/client.properties ping
```

W drugim terminalu `SendClient` z czwartym parametrem czeka na odpowiedź (czas w milisekundach):

```bash
java -cp "examples/target/classes:examples/target/dependency/*" messaging.example.SendClient examples/config/client.properties ping "Hello" 3000
```

Oczekiwany wynik: `Odpowiedź od ping@dom1: Hello`. Ping serwer pomija wiadomości od samego siebie,
żeby nie wpaść w nieskończoną pętlę.

### Forward serwer

Klient, który każdą odebraną wiadomość przesyła dalej pod jeden wskazany adres (treść bez zmian):

```bash
java -cp "examples/target/classes:examples/target/dependency/*" messaging.example.ForwardServer examples/config/client.properties <własny adres> <adres docelowy>
```

Przykład łańcucha klient → `fwd1` → `fwd2` → `ping` (każdy w osobnym terminalu, przy działającym demonie):

```bash
java -cp "examples/target/classes:examples/target/dependency/*" messaging.example.PingServer examples/config/client.properties ping
java -cp "examples/target/classes:examples/target/dependency/*" messaging.example.ForwardServer examples/config/client.properties fwd2 ping
java -cp "examples/target/classes:examples/target/dependency/*" messaging.example.ForwardServer examples/config/client.properties fwd1 fwd2
java -cp "examples/target/classes:examples/target/dependency/*" messaging.example.SendClient examples/config/client.properties fwd1 "Lancuch" 2500
```

Wiadomość przechodzi przez `fwd1` i `fwd2` do `ping`. Odpowiedź ping serwera trafia do `fwd2`, który jej
nie przesyła z powrotem do ping serwera (zabezpieczenie przed pętlą). Klient nie dostaje odpowiedzi,
bo `fwd1` i `fwd2` przesyłają wiadomość jako nowy nadawca – przebieg widać w konsolach serwerów.

### Bufor dla niezarejestrowanych adresatów

Najpierw wysyłamy wiadomości na adres, którego jeszcze nie ma, a potem rejestrujemy go odbiorcą:

```bash
java -cp "examples/target/classes:examples/target/dependency/*" messaging.example.SendClient examples/config/client.properties pozniej "Pierwsza"
java -cp "examples/target/classes:examples/target/dependency/*" messaging.example.SendClient examples/config/client.properties pozniej "Druga"
java -cp "examples/target/classes:examples/target/dependency/*" messaging.example.ReceiveClient examples/config/client.properties pozniej
```

Odbiorca otrzymuje obie wiadomości w kolejności nadania. W logu demona widać wpisy o zapisaniu
wiadomości w buforze oraz o przeniesieniu ich po rejestracji adresu.

## Testy

```bash
mvn test
```

Testy `RoutingTest` sprawdzają konfigurację, rejestrację pełnych adresów, lokalną dostawę,
bufor niezarejestrowanych klientów, brak trasy, kolejkę peera offline, ponowienie po błędzie zapisu,
transport aktywny, przekazanie przez pośredni demon i odpowiedź oraz współbieżne dodawanie wiadomości.
Połączenia klient-demon w testach używają TCP, a połączenia między demonami są symulowane w pamięci.
Testy są też wykonywane automatycznie przez `mvn clean package dependency:copy-dependencies`.

## Znane ograniczenia

- Bufor wiadomości dla niezarejestrowanych adresatów nie ma ograniczenia rozmiaru ani czasu przechowywania.
- Nieodebrane wiadomości z kolejki rozłączającego się klienta są usuwane (i logowane).
- `SendResult.Code.OK` oznacza zapisanie pakietu do połączenia z demonem, a nie dostarczenie go adresatowi.
- Połączenia TCP między demonami, connect/reconnect i obsługa jednoczesnych połączeń należą do zadania 24.
- Do tego czasu zdalne wiadomości pozostają w kolejkach `PeerOutbox`.
