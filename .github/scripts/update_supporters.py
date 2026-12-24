"""Writes the public supporters feed into SUPPORTERS.md (everyone) and README.md (the newest names)."""
import html
import json
import os
import re
import sys
import urllib.request

START, END = "<!-- SUPPORTERS:START -->", "<!-- SUPPORTERS:END -->"
EMPTY = "_No names yet. You could be the first!_"
README_NAMES = 20
LINKS = re.compile(r"(https?://|www\.)\S*|\S+@\S+", re.IGNORECASE)


def plain(name):
    """A name as plain text: links and emails removed, HTML and Markdown escaped."""
    name = " ".join(LINKS.sub("", name).split())
    return re.sub(r"([\\`*_{}\[\]()#+\-.!|~>])", r"\\\1", html.escape(name, quote=False))


def names_from(feed):
    names = (plain(n) for n in feed.get("wall", []) if isinstance(n, str))
    return list(dict.fromkeys(n for n in names if n))


def replace_section(text, body):
    head, rest = text.split(START, 1)
    _, tail = rest.split(END, 1)
    return f"{head}{START}\n{body}\n{END}{tail}"


def render(names):
    everyone = "\n".join(f"- {n}" for n in names) or EMPTY
    newest = " · ".join(names[:README_NAMES]) or EMPTY
    return {"SUPPORTERS.md": everyone, "README.md": newest}


def main():
    request = urllib.request.Request(os.environ["FEED_URL"], headers={"User-Agent": "getter-readme-action"})
    with urllib.request.urlopen(request, timeout=20) as response:
        feed = json.load(response)

    names = names_from(feed)
    with open("SUPPORTERS.md", encoding="utf-8") as f:
        listed = f.read().split(START, 1)[1].split(END, 1)[0].strip()
    if not names and not feed.get("updated") and listed != EMPTY:
        sys.exit("The feed has no data, but names are already listed. Keeping the current list.")

    for path, body in render(names).items():
        with open(path, encoding="utf-8") as f:
            text = f.read()
        updated = replace_section(text, body)
        if updated != text:
            with open(path, "w", encoding="utf-8") as f:
                f.write(updated)
    print(f"{len(names)} supporters listed.")


if __name__ == "__main__":
    main()
