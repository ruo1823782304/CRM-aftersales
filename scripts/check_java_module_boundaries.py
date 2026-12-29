"""Check Java main/test imports against real Maven module dependencies; no compilation or writes."""
from pathlib import Path
import re
import xml.etree.ElementTree as ET

NS = {"m": "http://maven.apache.org/POM/4.0.0"}
PACKAGE = re.compile(r"^\s*package\s+([\w.]+)\s*;", re.MULTILINE)
IMPORT = re.compile(r"^\s*import\s+(?:static\s+)?([\w.]+(?:\*)?)\s*;", re.MULTILINE)


def import_owners(name, classes):
    # Wildcard packages can be shared; only reject when none of their classes is visible.
    wildcard = name.endswith(".*")
    name = name.removesuffix(".*")
    prefix = name
    while "." in prefix:
        if prefix in classes:
            return {classes[prefix]}
        prefix = prefix.rpartition(".")[0]
    return {owner for klass, owner in classes.items() if klass.rpartition(".")[0] == name} if wildcard else set()


def check(backend):
    projects = {folder.name: ET.parse(folder / "pom.xml").getroot()
                for folder in backend.iterdir() if folder.is_dir() and (folder / "pom.xml").is_file()}
    dependencies = {}
    for module, pom in projects.items():
        dependencies[module] = [(dep.findtext("m:artifactId", namespaces=NS), dep.findtext("m:scope", default="compile", namespaces=NS))
                                for dep in pom.findall("m:dependencies/m:dependency", NS)
                                if dep.findtext("m:artifactId", namespaces=NS) in projects]
    classes, sources = {}, []
    for module in projects:
        for scope in ("main", "test"):
            for source in (backend / module / "src" / scope / "java").rglob("*.java"):
                text = source.read_text(encoding="utf-8-sig")
                sources.append((module, scope, source, text))
                package = PACKAGE.search(text)
                if scope == "main" and package:
                    classes[package[1] + "." + source.stem] = module
    errors = []
    for module, scope, source, text in sources:
        visible = {module}
        pending = [dep for dep, kind in dependencies[module] if scope == "test" or kind not in ("test", "runtime")]
        while pending:
            dep = pending.pop()
            if dep == module:
                errors.append(f"{module}/pom.xml: circular module dependency; do not add reverse dependencies to bypass this check")
                break
            if dep in visible:
                continue
            visible.add(dep)
            pending.extend(child for child, kind in dependencies[dep] if kind not in ("test", "runtime"))
        for imported in IMPORT.findall(text):
            owners = import_owners(imported, classes)
            if owners and not owners.intersection(visible):
                errors.append(f"{source.relative_to(backend)}: {imported} belongs to {', '.join(sorted(owners))}, unavailable to {module}")
    return errors, len(sources)


if __name__ == "__main__":
    errors, count = check(Path(__file__).resolve().parents[1] / "RuoYi-Vue-master")
    if errors:
        raise SystemExit("Java module boundary violations:\n" + "\n".join(errors))
    print(f"PASS: {count} Java main/test files respect Maven module import boundaries; isolated compilation is still required.")
