# PaperChat

Client Telegram **non ufficiale** per il **Mudita Kompakt** (E Ink 480×800, 16 grigi, senza Google Play Services).
L'aspetto ricalca l'app SMS del Kompakt: elenco con nome in grassetto, data a destra e linee tratteggiate,
fumetti a bordo sottile (ricevuti) e spesso (inviati), orario sotto il fumetto, pagine invece dello scroll.

| Elenco chat | Conversazione | Profilo | Emoji | Sticker | Allegati | Vocale |
|---|---|---|---|---|---|---|
| ![](docs/4_chats.png) | ![](docs/9_chat_media.png) | ![](docs/10_profile.png) | ![](docs/12_emoji.png) | ![](docs/13_stickers.png) | ![](docs/14_attach.png) | ![](docs/18_recording_voice.png) |

Gli screenshot sono generati dai test con chat inventate.

## Versione 1.0.0: pronta per Mudita Apps Connect
- **Rispondi a un messaggio**: tieni premuto un messaggio → *↩ Rispondi*; sopra la barra di scrittura compare
  "Rispondi a …" con ✕ (o Indietro) per annullare. Le risposte mostrano il messaggio citato sopra il fumetto.
- **Inoltra**: nel menu del messaggio, apre l'elenco delle chat a pagine; il messaggio arriva con "Inoltrato da…".
  Il menu ha sempre file pari di pulsanti (Rispondi | Inoltra, Copia | Preferito, Fissa | Chiudi; con Salva, Chiudi
  occupa una riga intera).
- **Salva nel telefono** foto, video, videomessaggi e file ricevuti: *⤓ Salva* nel menu del messaggio, o l'icona ⤓ nella
  foto a schermo intero (ora la foto si apre toccandola) e nel video. Foto e video vanno nella Galleria, album
  *PaperChat* (Immagini/PaperChat, Film/PaperChat), gli altri file in Download/PaperChat. Nessun permesso richiesto.
- **Vibrazione** all'arrivo di un messaggio: due impulsi da 350 ms come l'app Messaggi del Kompakt (prima c'erano
  solo due impulsi da 60 ms, quasi impercettibili). Non con il telefono silenzioso o in Non disturbare.
  Impostazioni → *All'arrivo di un messaggio*: ☀ Accendi schermo e 〰 Vibra, attivi di default. I canali delle
  notifiche sono ora `msg2_<suono>` (senza vibrazione di sistema); i suoni sono gli stessi.
- Elenco chat: le righe riempiono la pagina fino ai pulsanti (sul Kompakt 7 chat per pagina invece di 6).
- Build di rilascio ottimizzata con R8 (circa 30 MB), regole in `app/proguard-rules.pro` per TDLib e il motore delle chiamate;
  provata sul Kompakt.
- Materiale per lo store in `store/`: `LISTING.md` (descrizioni it/en, permessi, informativa privacy, regole Telegram,
  licenza), `icon_512.png`, screenshot 480×800 con chat inventate.
- Firma: chiave dedicata `~/PaperApps/.keys/paperchat-release.jks` (alias `paperchat`, fuori da ogni repository), letta da
  `keystore.properties` (password compresa; mai nel repository). Va conservata con una copia di sicurezza: senza, l'app
  sullo store non si può più aggiornare. Senza `keystore.properties` la build di rilascio usa la chiave di debug.
  Impronta SHA-256 del certificato: `ac753e78dab6aef6156f374d372eb22ed299253faafd52c6be9d8fca3d19a239`.
  APK firmato: `dist/PaperChat-1.0.0.apk`.
  `source ../env.sh && ./gradlew assembleRelease` → `app/build/outputs/apk/release/app-release.apk`.

## Novità della versione 0.7.1
- **Corretto il crash alla risposta**: WebRTC non conosceva il contesto Android (`ContextUtils.initialize`), il motore
  si fermava appena l'altro rispondeva e creava il dispositivo audio.
- **Reazioni** come in Telegram: tieni premuto un messaggio, in cima al menu c'è la riga di emoji rapide
  (quelle permesse in quella chat). Sotto il fumetto le reazioni "👍 2"; le tue sono in negativo e si tolgono toccandole.
- **Lo schermo si accende all'arrivo di un messaggio** (Impostazioni → *Accendi lo schermo*, attivo di default).
- **Notifiche come Telegram**: un canale per ogni suono, e il suono di PaperChat lo suona il sistema
  (modalità silenziosa, vibrazione e Non disturbare gestite da Android).
- **Sicurezza**: nella 0.7 PaperChat restava visibile sopra il blocca schermo; ora solo la schermata di chiamata lo fa.
- **Blocca schermo del Kompakt**: lo gestisce MuditaOS (la sua "casella notifiche"), che mostra solo le app scelte
  nelle sue impostazioni; il badge sull'icona invece funziona (PaperChat nella Home).

## Novità della versione 0.7: chiamate Telegram
- **Chiamate vocali** come in Telegram: icona del telefono nell'intestazione delle chat private, o *Chiama* nel profilo
  (il numero di telefono nel profilo apre ancora il telefono normale). In arrivo: schermata intera, anche sul blocca
  schermo, con *Rispondi* / *Rifiuta* e la suoneria del telefono. Durante la chiamata: durata, *Muto*, *Vivavoce*,
  *Riaggancia* e le 4 emoji della chiave di cifratura (le stesse sui due telefoni: la chiamata è cifrata end-to-end).
- **Il motore**: TDLib fa la segnalazione (avvio, risposta, chiavi, server); l'audio passa da **tgcalls + WebRTC**,
  il motore ufficiale di Telegram, compilato con i file CMake di **Telegram X** (l'app ufficiale basata su TDLib).
  Modulo `calls/`; sorgenti con `tools/fetch-calls.sh`, libvpx e FFmpeg (solo decoder H.264) con
  `tools/build-calls-deps.sh`, poi Gradle compila il resto (circa 1.000 file C++, NDK 30). L'APK passa a circa 38 MB.
- **Videochiamate: no.** Telegram X, il riferimento ufficiale con TDLib, gestisce solo l'audio; il video
  richiederebbe di scrivere da zero il collegamento video (sul modello di Telegram Android). Il Kompakt ha
  comunque solo la fotocamera posteriore e lo schermo E Ink mostrerebbe il video a scatti.
- **Licenza**: il motore viene da Telegram X, che è GPLv3: PaperChat con le chiamate è quindi GPLv3 (file `LICENSE`)
  e il suo codice va pubblicato insieme all'app.

## Novità della versione 0.6
- **Inglese**: tutta l'app è tradotta; segue la lingua del telefono oppure si sceglie in Impostazioni → Lingua
  (Telefono, Italiano, English). Anche le date ("yesterday", "Sunday") seguono la scelta.
- **"+" → Nuova chat**: i contatti (tocca per scrivere), una ricerca per *@nomeutente* o numero di telefono,
  e in cima *Nuovo gruppo*.
- **Barra in basso**: *Chat*, *Contatti*, *Profilo*, come in Telegram (occupa lo spazio vuoto in fondo).
- **Profilo personale**: foto (si cambia dalla galleria, ritagliata quadrata), nome, numero (si copia; per cambiarlo
  serve Telegram ufficiale), nome utente, bio e compleanno, modificabili toccandoli.
- **Stato emoji (Telegram Premium)**: la stellina accanto al nome si tocca e diventa un'altra emoji, scelta
  tra gli stati di Telegram (a pagine), per sempre, 1 ora, 8 ore o 2 giorni; *Togli lo stato* la rimette.
- **Chiamate e videochiamate: vedi la versione 0.7.**

## Novità della versione 0.5
- **Archivio.** Tieni premuta una chat → *Archivia la chat*. In cima all'elenco compare la riga *🗄 Archivio · N*,
  che apre le chat archiviate (come in Telegram; l'archivio è quello del tuo account, lo vedi anche altrove).
- **Silenzia** per *8 ore*, *24 ore*, *1 settimana* o *Sempre* (e *Riattiva le notifiche*), dallo stesso menu
  o dal profilo (*Notifiche › Notifiche e archivio*). Le chat silenziate hanno 🔕 e il numero dei non letti a contorno.
- **Suoni di PaperChat, generati da codice** (`notify/SoundSynth.kt`, nessun file audio nell'APK):
  *Aeroplano di carta* (predefinito: un soffio d'aria che passa, con il frullio delle ali di carta),
  *Foglio accartocciato*, *Pagina girata*, *Matita*, *Campanella*, *Goccia*, oltre al suono del telefono o nessuno.
  Si ascoltano in `docs/sounds/*.wav`. Rispettano modalità silenziosa, vibrazione e Non disturbare.
- **Suoneria per ogni chat**: nel menu della chat → *Suoneria*; il suono predefinito si sceglie in Impostazioni.
- **Gruppi e topic.** "+" in alto nell'elenco → *Nuovo gruppo*: scegli i membri dai contatti, il nome, e se usare
  i topic. Un gruppo con topic si apre sull'elenco dei topic, come in Telegram: "+" per crearne uno,
  tieni premuto per rinominarlo, chiuderlo/riaprirlo o eliminarlo. Messaggi, allegati, vocali e fissati restano
  nel topic. Nel profilo del gruppo un amministratore può attivare o spegnere i topic.
- **Guida al primo avvio**: cos'è PaperChat, come si usa sull'E Ink, accesso, notifiche, dati (rivedibile da Impostazioni → Guida).
- **Cronologia completa.** PaperChat considerava finita una conversazione quando TDLib rispondeva con pochi messaggi
  (succede con la rete lenta): ora è finita solo quando Telegram non restituisce più nulla. Provato sul Kompakt.

## Novità della versione 0.4
- **Menu del messaggio:** tieni premuto un messaggio (testo, foto, sticker, vocale…) per aprire, al posto della tastiera,
  i pulsanti *★ Preferito*, *📌 Fissa in alto*, *Copia*, *Chiudi*.
- **Preferiti con la stellina.** Un messaggio preferito mostra ★ accanto all'orario e si ritrova nel profilo,
  *Media → Preferiti* (la scheda che prima era GIF). Telegram non ha i preferiti per chat: PaperChat li salva sul
  telefono (`files/starred.json`), con una copia del testo, così restano leggibili anche se il messaggio è lontano.
  Un tocco apre il testo intero, la foto, il file o il vocale.
- **Messaggi fissati** come in Telegram (valgono per tutti nella chat, anche sugli altri dispositivi):
  in alto c'è la barra con l'ultimo messaggio fissato; toccandola si vedono tutti i fissati, a pagine.
  Il messaggio fissato mostra 📌 accanto all'orario. Nei gruppi serve il permesso di fissare: se manca, compare l'errore di Telegram.
- **Icona sul Kompakt:** il launcher teneva in memoria la vecchia icona; dopo averlo riavviato mostra l'aeroplano.

## Novità della versione 0.3.1
- **Nuova icona:** un aeroplano di carta a tratto, con una scia tratteggiata (`docs/icon.png`). È ispirato a Telegram
  ma non ne copia il logo, che le regole dell'API vietano di usare. È un'icona adattiva: resta intera anche nelle maschere rotonde.
- **Corretto il crash di Profilo → Media.** La schermata provava a riempire la pagina prima di sapere di quale chat si
  trattasse e richiamava se stessa all'infinito (`StackOverflowError`). Il test ora simula risposte lente come quelle vere;
  provato sul Kompakt con Foto, File e Link.

## Novità della versione 0.3
- **Emoji animate e sticker animati.** Un messaggio con una sola emoji, in Telegram, diventa un'emoji grande animata:
  PaperChat la mostrava come "[Messaggio non supportato]" (tipo `MessageAnimatedEmoji` non gestito). Ora è uno sticker.
- **Gli sticker animati si muovono anche sul Kompakt.** Il Kompakt spegne le animazioni di sistema
  (`animator_duration_scale = 0`) e il riproduttore di Lottie si fermava subito: ora i fotogrammi li fa avanzare
  PaperChat (circa 15 al secondo), una volta al tocco, poi lo sticker torna fermo.
- **Videomessaggio tondo davvero tondo.** La fotocamera registra un rettangolo, che Telegram mostrava come video
  verticale: dopo la registrazione PaperChat lo ritaglia in un quadrato 384×384 già dritto (decodifica, OpenGL,
  ricodifica H.264, audio originale), come le app ufficiali. Provato sul Kompakt: 3 secondi in 1,5 secondi.
  L'anteprima nel cerchio non è più schiacciata.
- **Notifiche e badge.** In Impostazioni → Notifiche: *Sempre* (predefinita: PaperChat resta connessa, i messaggi arrivano
  subito, c'è una piccola notifica fissa), *15 min* (controllo periodico, batteria quasi intatta) o *No*.
  Una notifica per chat con gli ultimi messaggi, come Telegram; niente notifiche per le chat silenziate né per la chat aperta;
  spariscono quando leggi (anche da un altro dispositivo). Compaiono sul blocca schermo e danno il badge
  all'icona (il launcher li conta). Riparte da sola dopo il riavvio del telefono.
  Se usi ancora Telegram ufficiale, riceverai le notifiche due volte: spegnile in una delle due app.
- **Media, file e link nel profilo.** Pulsante *Media* nel profilo: schede Foto, File, Link, Vocali, Musica (e dalla 0.4 Preferiti)
  con il numero di elementi, a pagine. Le foto in griglia con dithering; un tocco apre foto, video, file, link o vocale.

## Novità della versione 0.2
- **Vocali e videomessaggi tondi.** A campo vuoto il pulsante quadrato registra: **tieni premuto** per registrare,
  rilascia per inviare, scorri a sinistra per annullare. **Un tocco** passa dal microfono 🎤 al video tondo ⏺ e viceversa,
  come in Telegram. Il vocale è Opus/OGG con la forma d'onda; il video tondo usa la fotocamera frontale se c'è
  (altrimenti quella posteriore), dura al massimo 60 secondi e mostra l'anteprima in un cerchio.
- **Spilletta degli allegati:** Galleria (foto e video), Fotocamera, File, Sondaggio, Posizione, Contatto.
  Prima di inviare foto, video, file e contatti c'è l'anteprima con la didascalia, come in Telegram.
  La posizione si invia senza mappa (sull'E Ink sarebbe una grossa immagine grigia).
- **Emoji e sticker:** il pulsante 🙂 apre un pannello al posto della tastiera, con le schede Emoji e Sticker.
  Si sfoglia a pagine ‹ ›; gli sticker sono quelli installati sul tuo account, più i recenti. Un tocco su uno sticker lo invia.
- **Sticker animati:** fermi per impostazione; **un tocco** li anima una volta, in grigi, poi tornano fermi.
  Così lo schermo E Ink non sfarfalla e non consuma batteria. Funziona con i .tgs (Lottie) e con i video sticker .webm.
- **Profilo:** toccando il nome in alto nella chat (o il mittente in un gruppo, o un contatto condiviso) si apre il profilo:
  foto, stato, telefono, nome utente, bio, compleanno, gruppi in comune, con "Invia messaggio" e "Chiama".
  Per gruppi e canali: membri, descrizione, link.
- **Media nei messaggi:** foto con dithering, sticker, vocali (tocca ▶ per ascoltare), videomessaggi tondi e video
  (tocca per riprodurli una volta), file (si aprono con l'app adatta), posizioni, contatti, sondaggi (tocca un'opzione per votare).

## Cosa fa (versione 0.1)
- **Accesso** con numero di telefono, codice (arriva all'app Telegram ufficiale o via SMS), password della
  verifica in due passaggi ed email se Telegram la chiede. "Cambia numero" ricomincia da capo.
- **Elenco chat** a pagine con ‹ ›: chat non lette con "●" accanto alla data e il numero di messaggi in un riquadro nero.
  "Tu:" davanti ai tuoi ultimi messaggi, il nome del mittente nei gruppi.
- **Conversazione** a pagine: si apre sui messaggi più recenti, ▲ porta ai precedenti, ▼ torna indietro.
  Separatori di giorno "• oggi •", ✓ inviato / ✓✓ letto, nome del mittente sopra i fumetti nei gruppi.
  I messaggi troppo lunghi per una pagina si toccano e si leggono a pagine.
- **Scrivere** messaggi di testo. I canali in cui non puoi scrivere mostrano "Solo lettura".
- Foto, video, sticker e file compaiono come segnaposto: "[Foto] didascalia", "[Sticker 😀]"…
- I messaggi sponsorizzati dei canali vengono mostrati, come richiesto dalle regole dell'API di Telegram.

## Leggerezza della grafica: come la verifichiamo
Ogni schermata ha uno screenshot generato dai test su un Kompakt simulato (`docs/`), da controllare con queste regole:
nero su bianco, pagine invece dello scroll, niente animazioni continue. Gli unici movimenti sono quelli chiesti con
un tocco: lo sticker che si anima una volta, il video che si riproduce, l'anteprima della fotocamera mentre registri.
I test controllano anche che, finita l'animazione, lo sticker torni fermo.

## Notifiche
Senza Google Play Services Telegram non può "spingere" le notifiche: PaperChat resta connessa con TDLib
(servizio in primo piano, modalità *Sempre*) oppure si collega ogni 15 minuti (JobScheduler).
Il consumo della modalità *Sempre* va misurato sul Kompakt in un giorno normale.

## Chiavi dell'API (api_id e api_hash)
Ogni app Telegram deve avere le proprie. Si creano una volta sola su <https://my.telegram.org> → *API development tools*
(nome app: PaperChat, piattaforma: Android). Poi in `paperchat/local.properties`:
```
telegram.apiId=1234567
telegram.apiHash=0123456789abcdef0123456789abcdef
```
`local.properties` è in `.gitignore`: le chiavi non finiscono mai nel repository. Senza chiavi l'app compila
e i test funzionano, ma l'accesso vero no (la prima schermata lo segnala).

Regole di Telegram da rispettare (<https://core.telegram.org/api/terms>): niente "Telegram" nel nome né il logo,
l'utente deve sapere che l'app usa l'API di Telegram (lo dicono la schermata di accesso e le impostazioni),
mostrare i messaggi sponsorizzati nei canali. Gli account che accedono da client non ufficiali sono tenuti
sotto osservazione: per le prime prove meglio un account secondario.

## TDLib
PaperChat usa [TDLib](https://github.com/tdlib/td), la libreria ufficiale di Telegram, compilata dal codice
sorgente per arm64 (il Kompakt) con interfaccia Java:
```bash
tools/build-tdlib.sh          # la prima volta circa un'ora
```
Lo script usa NDK 23.2 e CMake 3.22.1 dell'SDK in `../.toolchain`, PHP e gperf, e copia il risultato
in `tdlib/` (fuori dal repository). La versione è fissata in `tools/tdlib.version`.
La libreria pesa circa 16 MB; con Lottie (sticker animati) e androidx l'APK di debug arriva a circa 28 MB.
Una build di rilascio con R8 eliminerebbe gran parte delle classi androidx non usate.

## Compilare e provare
```bash
source ../env.sh && ./gradlew testDebugUnitTest assembleDebug
```
I test (30) girano su un Kompakt simulato con chat inventate (`FakeTelegram`, con un vero sticker .tgs) e salvano gli screenshot in
`app/build/screens/`. L'APK di prova va in `dist/`.

## Struttura
```
app/src/main/java/app/paperchat/
  MainActivity.kt      sceglie la schermata in base allo stato dell'accesso
  data/Telegram.kt     interfaccia verso Telegram e modello (Chat, Message…)
  data/TdTelegram.kt   implementazione con TDLib
  ui/Kit.kt            stile dell'app SMS del Kompakt: barra, linea spessa, linee tratteggiate, fumetti
  ui/LoginScreens.kt   avvio, accesso, impostazioni
  ui/ChatListScreen.kt elenco chat a pagine
  ui/ChatScreen.kt     conversazione a pagine, media nei fumetti, barra con spilletta, emoji e registrazione
  ui/Panels.kt         pannello emoji/sticker e pannello degli allegati
  ui/MoreScreens.kt    profilo, nuovo sondaggio, posizione, anteprima d'invio, riproduzione video
  ui/Media.kt          immagini con dithering, sticker fermi e animati al tocco, vocali
  ui/Recorders.kt      registrazione di vocali (Opus) e videomessaggi tondi (Camera2)
  ui/SquareVideo.kt    ritaglio quadrato e raddrizzamento dei videomessaggi (MediaCodec + OpenGL)
  ui/SharedMediaScreen.kt  media, file e link del profilo; visualizzatore di foto
  notify/Notifications.kt  notifiche, servizio "sempre connessa", controllo periodico, riavvio
  notify/SoundSynth.kt     i suoni di PaperChat, sintetizzati (rumore filtrato, toni smorzati)
  notify/SoundPlayer.kt    suono predefinito e per chat, modalità silenziosa e vibrazione
  ui/ChatAdmin.kt          opzioni della chat, scelta del suono, nuovo gruppo, topic, guida al primo avvio
  ui/Me.kt                 barra in basso, contatti e nuova chat, profilo personale, stato emoji
  Lang.kt                  lingua dell'app (telefono, italiano, inglese)
  call/CallManager.kt      chiamate: TDLib + motore tgcalls, suoneria, audio, notifica di chiamata
  ui/CallScreen.kt         schermata di chiamata
calls/                     modulo del motore di chiamata (tgcalls + WebRTC da Telegram X, GPLv3)
app/src/debug/         DebugActivity (solo build di debug): prova del ritaglio video e notifica di prova
design/                note sullo stile (gli screenshot del Kompakt hanno dati reali: restano locali)
```

## Candidati per PaperKit
`Kit.bar`, la linea spessa, `DashedLine`, le icone senza bordo e i fumetti potrebbero servire anche ad altre app.
PaperChat usa 18sp per il testo (come le app di sistema del Kompakt) invece dei 16sp di PaperKit.
