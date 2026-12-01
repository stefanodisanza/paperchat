# PaperChat: il linguaggio visivo dell'app SMS del Kompakt

Note ricavate dagli screenshot in questa cartella (MuditaOS K 2.0). PaperChat (client Telegram)
deve sembrare un'app di sistema del Kompakt: stessa gerarchia, stesse linee, stesse proporzioni.
Gli screenshot contengono nomi e numeri reali: restano qui come riferimento, non vanno pubblicati.

## Elenco conversazioni (`kompakt_sms_lista.jpg`)
- Barra in alto: titolo **"SMS"** grande e in grassetto a sinistra. A destra tre icone a tratto
  (matita = modifica, cursori = filtro) e **"+" in un quadrato nero pieno** per la nuova conversazione:
  l'azione principale è l'unico elemento invertito.
- Sotto la barra c'è una **linea nera spessa** (~3px) a tutta larghezza che separa intestazione e contenuto.
- Riga della conversazione: **nome in grassetto** (~20sp) a sinistra, **data/ora piccola a destra**
  ("35 min", "sabato", "23 nov"). Sotto c'è l'anteprima del messaggio su una riga, testo normale, troncata con "…".
- Tra le righe ci sono **linee tratteggiate sottili**, non riquadri. Nessun avatar.
- A destra c'è una barra di scorrimento sottile con frecce ▲ ▼: il sistema scorre, ma noi useremo pagine
  con ‹ › (regola PaperKit) mantenendo lo stesso aspetto delle righe.

## Modalità modifica (`kompakt_sms_modifica.jpg`)
- Al posto del titolo: **X** a sinistra e "Modifica" in grassetto.
- Ogni riga ha una **casella quadrata a tratto** a sinistra; il resto della riga è invariato.

## Conversazione (`kompakt_sms_chat.jpg`, `kompakt_sms_chat_tastiera.jpg`)
- Intestazione: **freccia ←** a sinistra, su due righe una piccola etichetta ("SMS"; per noi "Telegram"
  o "Gruppo · 12 membri") e sotto il **nome in grassetto grande**. A destra telefono e **"•••"** (menu).
  Poi la linea nera spessa.
- Fumetti con angoli arrotondati (~10px):
  - **ricevuti**: a sinistra, **bordo sottile** (1px);
  - **inviati**: a destra, **bordo spesso** (2–3px).
  Il tipo di bordo è l'unica differenza: niente grigi né riempimenti.
- **Orario sotto il fumetto**, piccolo, allineato al lato del fumetto (sinistra per i ricevuti, destra per gli inviati).
- **Separatore di data** centrato: "• 23 nov •".
- Testo del messaggio ~20sp, normale; fumetti larghi al massimo ~85% dello schermo.
- Barra di scrittura in basso, separata da una **linea nera spessa**: icona allegato-immagine a sinistra,
  campo senza bordo, pulsante **invio** (aeroplanino) in un quadrato arrotondato a bordo spesso a destra.

## Tipografia
- Font di sistema del Kompakt: una sans umanista simile a Lato. Su Android usare il font di sistema
  (non includerne uno) e verificare sul dispositivo.
- Due pesi soltanto: grassetto per nomi e titoli, regolare per il resto. Le date sono in corpo più piccolo.

## Da adattare per Telegram
- Gruppi: nome del mittente in grassetto piccolo sopra il fumetto ricevuto.
- Stato di invio (✓ / ✓✓) accanto all'orario degli inviati, in caratteri, non in icone colorate.
- Foto e sticker: anteprima con `Dither`, oppure segnaposto "[Foto]" / "[Sticker 😀]" toccabile.
- Messaggi non letti: nome e data dell'elenco in grassetto con un pallino nero "●" accanto alla data
  (da verificare: lo screenshot non mostra lo stato "non letto" degli SMS).
