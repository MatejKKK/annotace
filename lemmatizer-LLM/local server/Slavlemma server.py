"""Local HTTP server for amu-cai/slavlemma-large.

POST /lemmatize  {"lang": "cs", "phrase": "Karlovy univerzity", "max_new_tokens": 64}
returns          {"lemma": "...", "truncated": false}
"""
import json
from http.server import BaseHTTPRequestHandler, HTTPServer

import torch
from transformers import AutoModelForSeq2SeqLM, AutoTokenizer

MODEL = "amu-cai/slavlemma-large"
DEVICE = "cuda" if torch.cuda.is_available() else "cpu"
LANGUAGES = {"cs", "pl", "ru"}

tokenizer = AutoTokenizer.from_pretrained(MODEL)
model = AutoModelForSeq2SeqLM.from_pretrained(MODEL).to(DEVICE).eval()


def lemmatize(lang, phrase, max_new_tokens):
    inputs = tokenizer(f">>{lang}<< {phrase}", return_tensors="pt").to(DEVICE)
    with torch.no_grad():
        output = model.generate(**inputs, num_beams=5, max_new_tokens=max_new_tokens)[0]
    lemma = tokenizer.decode(output, skip_special_tokens=True, clean_up_tokenization_spaces=True)
    # without the end-of-sequence token the output hit the length limit
    truncated = tokenizer.eos_token_id not in output.tolist()
    return {"lemma": lemma, "truncated": truncated}


class Handler(BaseHTTPRequestHandler):
    def do_POST(self):
        if self.path != "/lemmatize":
            self.reply(404, {"error": "unknown path"})
            return
        try:
            body = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
            lang, phrase = body["lang"], body["phrase"]
            max_new_tokens = int(body["max_new_tokens"])
            if lang not in LANGUAGES or not phrase.strip() or max_new_tokens < 1:
                raise ValueError("invalid lang, phrase or max_new_tokens")
        except (KeyError, TypeError, ValueError, AttributeError) as e:
            self.reply(400, {"error": str(e)})
            return
        try:
            self.reply(200, lemmatize(lang, phrase.strip(), max_new_tokens))
        except Exception as e:
            self.reply(500, {"error": str(e)})

    def reply(self, status, payload):
        data = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)


if __name__ == "__main__":
    print(f"Model loaded on {DEVICE}, listening on http://127.0.0.1:8001")
    HTTPServer(("127.0.0.1", 8001), Handler).serve_forever()