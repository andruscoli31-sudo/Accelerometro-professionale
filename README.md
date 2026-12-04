# Sistema di acquisizione e feedback sonoro del passo

Applicazione Android per acquisire dati da accelerometri (telefono nella fase di prototipo, sensore sul tallone nella fase 3), registrarli in modo anonimo e, nelle fasi successive, analizzare il passo e restituire feedback sonoro.

**Non è un dispositivo medico** e non va usato su pazienti prima della valutazione normativa (fase 6).

## Struttura

- `docs/` : specifica di progetto (fase 0) e roadmap delle fasi.
- `sensing/` : codice Python di sviluppo: modello del campione, sorgenti dati, monitor di salute, scrittura sessioni. È il riferimento per la logica che poi verrà portata in Kotlin.
- `tests/` : test che verificano i criteri di accettazione della specifica.
- `android/` : applicazione Kotlin (da creare nella fase 1, parte Android).

## Principi

1. Nessuna app di terze parti per l'acquisizione: i dati vengono raccolti dal codice di questo progetto.
2. Il codice paziente anonimo (es. `PT_001`) è l'unico identificativo presente nell'app e nei file.
3. Ogni fase si chiude solo quando la verifica indicata nella roadmap passa.

## Test (Python)

```
python3 -m unittest discover -s tests -v
```

I test usano una registrazione di prova fissa (`ZIP_CAMMINATA` in `tests/test_fase1.py`). Il percorso va adattato se il file è in un'altra cartella.
