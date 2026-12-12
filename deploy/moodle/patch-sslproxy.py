from pathlib import Path

path = Path("/home/flow/moodle/html/config.php")
text = path.read_text()
if "sslproxy" not in text:
    marker = text.rfind("require_once")
    if marker < 0:
        raise SystemExit("config.php has no require_once")
    text = text[:marker] + "$CFG->sslproxy = true;\n" + text[marker:]
    path.write_text(text)
    print("SSLPROXY")
else:
    print("SSLPROXY_SET")
