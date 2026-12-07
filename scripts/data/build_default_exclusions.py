#!/usr/bin/env python3
"""Editorial starting exclusions, stored separately from published word scores."""
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
words = {w:int(s) for w,s in (line.split(";") for line in (ROOT/"data/wordlist.txt").read_text().splitlines())}
groups = {
    "Archaic, poetic, or specialized fill often encountered chiefly in crosswords":
        "ADIT ADITS ALEE ANOA ANIL ANILS ARIL ARILS OAST OASTS ODEA OLEO OLIO ORLE ERNE ERNES ERN ERNS ESNE ESNES ETUI ETUIS AGUE AGUES EER ERE SNEE SNEES ENATE ETERNE EMEER AMEER AMEERS ARTEL AGORAE OSIER OSIERS ODIC ODIST ODISTS ORT ORTS UDO ULU IRED IRES AROAR OER NEER EEN EENS EFT EFTS ERST HAE SAE TAE OMOO ANKUS ANKUSES TANTARA TANTARAS DHAMPIR ETALIA",
    "Specialized scientific forms selected for this initial general-audience profile":
        "ENOL ENOLS ALAE ALAR RETE TALI UVEA UVEAS UVEAL OLEATE OLEATES OLEIC ILEX ILEA ILEUM RNASE",
    "Compass abbreviations and abbreviated plural or reference fill":
        "ENE ESE SSE SSW NNE NNW WNW WSW RTES RTE RDS STS ESTD ETSEQ ATNO ATNOS ATWT XIS OMN",
    "Short foreign or partial forms selected for this initial profile":
        "AER ILE ILES ODA ODAS OSA OSAS OSOS OSSE RUH HIC",
    "Specific obscure historical entry identified during review of generated fill":
        "LOTHAIR",
    "Rare technical or literary forms identified in the first Sunday fill review":
        "STYLET STYLETS ARECA ARECAS AUREOLE AUREOLES ESPIED ESPIES RETSINA RETSINAS",
    "Awkward inflections selected for the initial starter preference profile":
        "TINSELS HOMIEST",
}
items=[]
for reason, text in groups.items():
    for word in text.split():
        if word in words:
            items.append({"word":word,"reason":reason,"sourceScore":words[word]})
items.sort(key=lambda item:item["word"])
assert len({x["word"] for x in items})==len(items)
record={
    "name":"Initial general-audience exclusions",
    "version":1,
    "authorship":"Crossword Studio editorial starter preferences, 2026-12-07; CC0-1.0",
    "description":"An editable starting preference list. These words are valid in many contexts. Exclusion here is not a judgment of the people, languages, or subjects associated with an entry.",
    "behavior":"Apply to automatic suggestions and full-grid fill. Preserve original published scores. Let the constructor remove any exclusion or enter a deliberate custom answer.",
    "caution":"This modest list cannot guarantee that every remaining word is familiar. It is not a comprehensive obscurity classifier or a substitute for editorial review.",
    "banned":[x["word"] for x in items],
    "entries":items,
    "excludedAtClean50":sum(x["sourceScore"]>=50 for x in items),
}
(ROOT/"data/default-exclusions.json").write_text(json.dumps(record,indent=2)+"\n")
(ROOT/"data/default-exclusions.txt").write_text(
    "# Crossword Studio initial general-audience exclusions, 2026-12-07. CC0-1.0.\n"
    "# Editable project preferences; original source scores are unchanged.\n"
    + "\n".join(record["banned"]) + "\n")
print(json.dumps({"count":len(items),"excludedAtClean50":record["excludedAtClean50"]}))
