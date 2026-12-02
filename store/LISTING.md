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

## Changelog (massimo 250 caratteri)

**🇬🇧 1.0.0** (237 caratteri)
First release: Telegram for E Ink, in pages. Text, voice and round video messages, photos, files, polls; replies, forwarding, reactions, stickers; voice calls; pinned and starred messages, archive, mute, topics; save media; paper sounds.

**🇮🇹 1.0.0** (237 caratteri)
Prima versione: Telegram per E Ink, a pagine. Testo, vocali, videomessaggi tondi, foto, file, sondaggi; risposte, inoltro, reazioni, sticker; chiamate; messaggi fissati e preferiti, archivio, silenzia, topic; salva media; suoni di carta.

---

## Privacy policy
Testo completo (inglese e italiano) in `store/PRIVACY.md`. Se il portale chiede un **URL**, dopo il push su GitHub:
https://github.com/stefanodisanza/paperchat/blob/main/store/PRIVACY.md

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
