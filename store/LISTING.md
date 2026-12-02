# PaperChat: materiale per Mudita Apps Connect

## Dati base
| Campo | Valore |
|---|---|
| Nome app | PaperChat |
| Package (ID applicazione) | `app.paperchat` |
| Versione | 1.0.0 (versionCode 11), prima pubblicazione |
| Prezzo | Gratuita |
| Categoria | Comunicazione |
| Connessione internet | Richiesta (servizio Telegram) |
| Account | Account Telegram dell'utente (accesso con numero di telefono) |
| Pubblicità / tracciamento | Nessuno |
| Lingue | Italiano, Inglese |
| Android minimo | 10 (API 29), target API 35, solo arm64-v8a |
| File | `dist/PaperChat-1.0.0.apk` (firmato con la chiave di rilascio) |
| Icona | `store/icon_100.png` (100×100) |
| Screenshot | `store/screenshots/*.png`: 5 schermate in inglese, 480×800 (risoluzione del Kompakt), chat inventate |
| Codice sorgente | https://github.com/stefanodisanza/paperchat |
| Licenza | GPLv3 (il motore delle chiamate viene da Telegram X): il codice sorgente va pubblicato, vedi sotto |

### Permessi e perché servono
| Permesso | Uso |
|---|---|
| Internet, stato della rete | Collegarsi a Telegram |
| Microfono | Messaggi vocali, videomessaggi e chiamate |
| Fotocamera | Foto e videomessaggi tondi |
| Posizione | Solo quando l'utente invia la propria posizione |
| Notifiche, servizi in primo piano, avvio all'accensione, batteria | Notifiche dei messaggi senza Google Play Services (connessione sempre attiva, a scelta dell'utente) |
| Microfono in primo piano, schermo intero, vibrazione, audio | Chiamate Telegram (anche a telefono bloccato) |
| Wake lock | Accendere lo schermo all'arrivo di un messaggio (disattivabile) |

---

## 🇮🇹 Italiano

**Descrizione breve (≤ 80 caratteri)**
Client Telegram non ufficiale pensato per lo schermo E Ink del Kompakt.

**Descrizione completa**
PaperChat è un client Telegram non ufficiale disegnato per lo schermo E Ink del Mudita Kompakt: nero su bianco, testo grande e leggibile, pagine invece dello scorrimento e nessuna animazione inutile. L'aspetto riprende l'app Messaggi del Kompakt, così si sente parte del telefono.

• Chat, gruppi e canali, con pagine ‹ › e frecce ▲ ▼ invece dello scorrimento
• Messaggi di testo, risposte, inoltro, vocali, videomessaggi tondi, foto, video, file, sondaggi, posizione e contatti
• Foto, video e file ricevuti salvabili nella Galleria del telefono
• Emoji, sticker (anche animati, al tocco) e reazioni ai messaggi
• Chiamate vocali Telegram cifrate end-to-end
• Messaggi fissati, preferiti con la stellina, archivio, silenzia per 8 ore, 24 ore, 1 settimana o sempre
• Gruppi con topic, come in Telegram
• Profilo con foto, bio, nome utente, compleanno e stato emoji (Premium)
• Suoni originali "di carta" generati dall'app, con suoneria diversa per ogni chat
• Notifiche anche senza Google Play Services, con badge sull'icona e schermo che si accende
• Italiano e inglese

PaperChat usa l'API ufficiale di Telegram tramite TDLib, ma non è un'app di Telegram e non è affiliata a Telegram. Serve un account Telegram.

**Novità di questa versione**
Prima versione.

---

## 🇬🇧 English

**Short description (≤ 80 chars)**
Unofficial Telegram client designed for the Kompakt's E Ink screen.

**Full description** (483 characters, limit 500)
PaperChat is an unofficial Telegram client designed for the E Ink screen of the Mudita Kompakt: black on white, large text, pages instead of scrolling, no animations.

Chats, groups with topics and channels; replies, forwarding, voice and round video messages, photos, files, polls, stickers and reactions; encrypted voice calls; pinned and starred messages, archive, mute; notifications without Google services.

Uses the official Telegram API (TDLib); not affiliated with Telegram.

**What's new**
First release.

---

## Changelog

**🇬🇧 1.0.0 – First release**
- Chats, groups and channels in pages, designed for E Ink (no scrolling, no animations)
- Text, voice and round video messages, photos, videos, files, polls, location, contacts
- Reply to and forward a single message; save received photos, videos and files to the phone
- Emoji, stickers (animated on tap) and message reactions
- End-to-end encrypted Telegram voice calls
- Pinned and starred messages, archive, mute (8 h, 24 h, 1 week, always), groups with topics
- Personal profile with photo, bio, username, birthday and emoji status
- Original paper-themed sounds, one per chat; vibration; notifications without Google Play Services
- English and Italian

**🇮🇹 1.0.0 – Prima versione**
- Chat, gruppi e canali a pagine, pensati per l'E Ink (niente scorrimento, niente animazioni)
- Messaggi di testo, vocali e videomessaggi tondi, foto, video, file, sondaggi, posizione, contatti
- Rispondi e inoltra il singolo messaggio; foto, video e file ricevuti salvabili nel telefono
- Emoji, sticker (animati al tocco) e reazioni ai messaggi
- Chiamate vocali Telegram cifrate end-to-end
- Messaggi fissati e preferiti, archivio, silenzia (8 ore, 24 ore, 1 settimana, sempre), gruppi con topic
- Profilo personale con foto, bio, nome utente, compleanno e stato emoji
- Suoni originali "di carta", uno per chat; vibrazione; notifiche senza Google Play Services
- Inglese e italiano

---

## Informativa privacy (da incollare dove il portale la chiede)
> **PaperChat: Informativa sulla privacy**
> PaperChat è un client per il servizio Telegram. I messaggi e i dati dell'account sono scambiati direttamente tra il telefono e i server di Telegram, secondo l'informativa di Telegram (telegram.org/privacy); lo sviluppatore di PaperChat non ha server propri e non riceve né raccoglie alcun dato. La copia locale delle chat è salvata solo nella memoria privata dell'app; i messaggi preferiti e le impostazioni (suonerie, lingua) restano solo sul dispositivo. L'app non contiene pubblicità né strumenti di analisi. Microfono, fotocamera e posizione sono usati solo quando l'utente registra, scatta o invia la posizione.
>
> **PaperChat: Privacy Policy**
> PaperChat is a client for the Telegram service. Messages and account data are exchanged directly between the phone and Telegram's servers, under Telegram's privacy policy (telegram.org/privacy); PaperChat's developer runs no servers and receives or collects no data. The local copy of chats is stored only in the app's private storage; starred messages and settings (sounds, language) stay on the device. The app contains no ads or analytics. Microphone, camera and location are used only when the user records, takes a picture or sends their location.

Se il portale chiede un **URL** per la privacy policy, il testo sopra va pubblicato su una pagina web.

## Terms of Use / EULA
Testo completo (inglese e italiano) in `store/TERMS.md`. Se il portale chiede un **URL**, dopo il push su GitHub:
https://github.com/stefanodisanza/paperchat/blob/main/store/TERMS.md

## Regole di Telegram per i client non ufficiali
- Nome senza "Telegram" e icona diversa dal logo di Telegram: ✓ (PaperChat, aeroplano di carta a tratto).
- L'utente sa che l'app usa l'API di Telegram: ✓ (guida al primo avvio, schermata di accesso, Impostazioni).
- Messaggi sponsorizzati nei canali mostrati: ✓.
- api_id proprio dello sviluppatore (my.telegram.org), compilato nell'app da `local.properties`.

## Licenza e codice sorgente (GPLv3)
Il motore delle chiamate (tgcalls + WebRTC, file CMake e codice di collegamento) viene da Telegram X, licenza GPLv3:
PaperChat distribuito con le chiamate è quindi GPLv3 e chi lo scarica deve poter avere il codice sorgente
(file `LICENSE`). Prima della pubblicazione serve un repository pubblico (es. GitHub) da indicare nella scheda.
