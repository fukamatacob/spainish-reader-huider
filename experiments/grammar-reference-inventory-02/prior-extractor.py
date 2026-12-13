"""Loss-preserving PCIC inventory for local research snapshots."""
from dataclasses import dataclass, field
from hashlib import sha256
from html.parser import HTMLParser
import argparse
import json
from pathlib import Path
import re

PAGES = ("a1-a2", "b1-b2", "c1-c2")
URL = "https://cvc.cervantes.es/ensenanza/biblioteca_ele/plan_curricular/niveles/02_gramatica_inventario_{}.htm"
VOID = set("area base br col embed hr img input link meta param source track wbr".split())
UNITS = {"li", "p", "h4", "h5", "h6", "dt", "dd"}
LEVEL = re.compile(r"[ABC][12]")
BRACKET = re.compile(r"\[([^\[\]]+)\]")


def compact(text):
    return " ".join(text.split())


@dataclass
class Node:
    tag: str
    attrs: dict = field(default_factory=dict)
    pos: tuple = (0, 0)
    children: list = field(default_factory=list)

    def walk(self, tag=None):
        if tag is None or self.tag == tag:
            yield self
        for child in self.children:
            if isinstance(child, Node):
                yield from child.walk(tag)

    def text(self):
        return "".join(child if isinstance(child, str) else child.text() for child in self.children)

    def own(self):
        return "".join(
            child if isinstance(child, str) else child.text()
            for child in self.children
            if isinstance(child, str) or child.tag not in {"ul", "ol", "dl"}
        )

    def encode(self):
        return {
            "tag": self.tag,
            "attrs": self.attrs,
            "pos": self.pos,
            "children": [child if isinstance(child, str) else child.encode() for child in self.children],
        }


class Parser(HTMLParser):
    def __init__(self):
        super().__init__(convert_charrefs=True)
        self.root = Node("document")
        self.stack = [self.root]
        self.implicit_closures = []

    def handle_starttag(self, tag, attrs):
        node = Node(tag, dict(attrs), self.getpos())
        self.stack[-1].children.append(node)
        if tag not in VOID:
            self.stack.append(node)

    def handle_startendtag(self, tag, attrs):
        self.stack[-1].children.append(Node(tag, dict(attrs), self.getpos()))

    def handle_endtag(self, tag):
        for index in range(len(self.stack) - 1, 0, -1):
            if self.stack[index].tag == tag:
                self.implicit_closures.extend((n.tag, n.pos) for n in self.stack[index + 1:])
                del self.stack[index:]
                return

    def handle_data(self, data):
        self.stack[-1].children.append(data)


def load(raw):
    parser = Parser()
    parser.feed(raw.decode("utf-8-sig", errors="strict"))
    parser.close()
    return parser


def records_inside(cell, page, table_id, level, ordinal, anchors):
    records = []
    href = URL.format(page) + "#" + table_id

    def visit(node, parent=None, heading=None):
        for child in node.children:
            if isinstance(child, str):
                continue
            if child.tag in {"h4", "h5", "h6"}:
                heading = child.attrs.get("id") or compact(child.text())
            owning = parent
            if child.tag in UNITS:
                own = compact(child.own())
                anchor = child.attrs.get("id") or heading or (parent or {}).get("id") or table_id
                fingerprint = sha256(f"{page}|{table_id}|{level}|{anchor}|{child.tag}|{own}".encode()).hexdigest()[:20]
                duplicate = anchors.get(fingerprint, 0)
                anchors[fingerprint] = duplicate + 1
                owning = {
                    "id": f"pcic:{page}:{table_id}:{level}:{fingerprint}" + (f":{duplicate}" if duplicate else ""),
                    "url": href,
                    "line": child.pos[0], "column": child.pos[1], "cell": ordinal,
                    "topic_anchor": heading,
                    "tag": child.tag, "parent": parent["id"] if parent else None, "text": own,
                    "bracket_notes": BRACKET.findall(own),
                }
                records.append(owning)
            visit(child, owning, heading)

    visit(cell)
    return records


def extract(raw, page):
    parsed = load(raw)
    content = next(n for n in parsed.root.walk() if n.attrs.get("id") == "col1")
    category = subcategory = None
    tables = []
    regions = []
    ignored = []
    anchors = {}
    for node in content.children:
        if isinstance(node, str):
            if node.strip():
                regions.append(node)
            continue
        if node.tag == "h2":
            category, subcategory = node.attrs.get("id"), None
        if node.tag == "h3":
            subcategory = node.attrs.get("id")
        if "flechas2" in node.attrs.get("class", "").split():
            ignored.append({"tag": node.tag, "pos": node.pos, "reason": "page navigation"})
            continue
        regions.append(node.encode())
        if node.tag != "table":
            continue
        table_id = node.attrs["id"]
        headers = {n.attrs.get("id"): compact(n.text()) for n in node.walk("th")}
        cells = []
        for ordinal, cell in enumerate(node.walk("td")):
            levels = [headers.get(key, "") for key in cell.attrs.get("headers", "").split()]
            levels = [label for label in levels if LEVEL.fullmatch(label)]
            level = levels[0] if len(levels) == 1 else None
            cells.append({
                "pos": cell.pos, "headers": cell.attrs.get("headers"), "level": level,
                "records": records_inside(cell, page, table_id, level, ordinal, anchors),
            })
        tables.append({"id": table_id, "category": category, "subcategory": subcategory, "cells": cells})
    return {
        "page": page, "hash": sha256(raw).hexdigest(),
        "implicit_closures": parsed.implicit_closures,
        "regions": regions, "ignored": ignored, "tables": tables,
    }


def save(path, value):
    path.write_text(json.dumps(value, ensure_ascii=False, sort_keys=True, indent=2) + "\n", encoding="utf-8")


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("inputs", type=Path)
    cli.add_argument("output", type=Path)
    args = cli.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    for page in PAGES:
        save(args.output / f"{page}.json", extract((args.inputs / f"{page}.html").read_bytes(), page))


if __name__ == "__main__":
    main()
