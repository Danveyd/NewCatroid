#!/usr/bin/env python3
import argparse
import re
import subprocess
import sys
import xml.etree.ElementTree as ET

FORBIDDEN_PATTERNS = [
    (re.compile(r"^src/"), "Files outside Android module (expected catroid/src/...)"),
    (re.compile(r"(^|/)\.cxx/"), "CMake/NDK build cache (.cxx/)"),
    (re.compile(r"(^|/)\.externalNativeBuild/"), "External native build cache"),
    (re.compile(r"(^|/)build/"), "Gradle build output directory"),
    (re.compile(r"(^|/)\.idea/"), "IDE configuration directory"),
    (re.compile(r"(^|/)\.claude/"), "Local AI agent directory (.claude/)"),
    (re.compile(r"\.(trace|hprof|prof)$|\.perfetto"), "Profiling trace file"),
    (re.compile(r"(^|/)hs_err_pid.*\.log$"), "JVM crash log"),
    (re.compile(r"(^|/)output-metadata\.json$"), "APK output metadata artifact"),
    (re.compile(r"^catroid/src/main/assets/app-classes\.jar$"), "Auto-generated app-classes.jar"),
    (re.compile(r"^catroid/src/main/jniLibs/.*/libgdx.*\.so$"), "Auto-copied libGDX native .so"),
]

LOCALES = [
    "catroid/src/main/res/values/strings.xml",
    "catroid/src/main/res/values-ru/strings.xml",
    "catroid/src/main/res/values-pt-rBR/strings.xml",
]

FMT_RE = re.compile(r"%(?:\d+\$)?[-#+ 0,(]*\d*(?:\.\d+)?[bBhHsScCdoxXeEfgGaAtT]")


def git(*args):
    return subprocess.check_output(["git", "--no-pager", *args], text=True, errors="replace")


def git_show(ref, path):
    try:
        return git("show", f"{ref}:{path}")
    except subprocess.CalledProcessError:
        return None


def strip_java_comments(src):
    src = re.sub(r"/\*.*?\*/", "", src, flags=re.S)
    src = re.sub(r"//[^\n]*", "", src)
    return src


def get_fmts(text):
    return FMT_RE.findall(text.replace("%%", ""))


def emit_error(errors, msg, path=None):
    errors.append(msg)
    if path:
        print(f"::error file={path}::{msg}")
    else:
        print(f"::error::{msg}")


def emit_warning(warnings, msg, path=None):
    warnings.append(msg)
    if path:
        print(f"::warning file={path}::{msg}")
    else:
        print(f"::warning::{msg}")


def check_xstream(head_ref, errors):
    path = "catroid/src/main/java/org/catrobat/catroid/io/XstreamSerializer.java"
    src = git_show(head_ref, path)
    if not src:
        return
    clean = strip_java_comments(src)
    seen = set()
    for alias, cls in re.findall(r'xstream\.alias\(\s*"([^"]+)"\s*,\s*([A-Za-z0-9_$.]+)\.class\s*\)', clean):
        key = (alias, cls)
        if key in seen:
            emit_error(errors, f"Duplicate XStream alias ({alias!r}, {cls}.class)", path)
        seen.add(key)
        short_cls = cls.split(".")[-1]
        if alias == "brick" and short_cls.endswith("Action"):
            emit_error(errors, f"Action class {short_cls} registered under 'brick' XStream alias", path)


def check_category_lists(head_ref, errors):
    path = "catroid/src/main/java/org/catrobat/catroid/ui/recyclerview/fragment/CategoryListFragment.java"
    src = git_show(head_ref, path)
    if not src:
        return
    clean = strip_java_comments(src)
    funcs = dict(re.findall(r"\b([A-Z0-9_]+)_FUNCTIONS\s*=\s*asList\((.*?)\);", clean, flags=re.S))
    params = dict(re.findall(r"\b([A-Z0-9_]+)_PARAMS\s*=\s*asList\((.*?)\);", clean, flags=re.S))
    for prefix, f_body in funcs.items():
        if prefix in params:
            nf = len(re.findall(r"R\.string\.\w+", f_body))
            np = len(re.findall(r"R\.string\.\w+", params[prefix]))
            if nf != np:
                emit_error(
                    errors,
                    f"{prefix}_FUNCTIONS ({nf} items) != {prefix}_PARAMS ({np} items)",
                    path,
                )


def load_all_default_string_keys(head_ref):
    keys = set()
    res_files = git("ls-tree", "-r", "--name-only", head_ref, "catroid/src/main/res/values").splitlines()
    for rf in res_files:
        if not rf.endswith(".xml"):
            continue
        txt = git_show(head_ref, rf)
        if not txt:
            continue
        try:
            root = ET.fromstring(txt)
        except ET.ParseError:
            continue
        for el in root.findall("string"):
            if "name" in el.attrib:
                keys.add(el.attrib["name"])
    bg = git_show(head_ref, "catroid/build.gradle") or ""
    for k in re.findall(r'resValue\s+"string"\s*,\s*"([^"]+)"', bg):
        keys.add(k)
    return keys


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--base", required=True)
    parser.add_argument("--head", required=True)
    args = parser.parse_args()

    mb = git("merge-base", args.base, args.head).strip()
    raw_changed = git("diff", "--name-status", mb, args.head).splitlines()
    changed = []
    for line in raw_changed:
        if not line.strip():
            continue
        parts = line.split("\t")
        st = parts[0]
        path = parts[-1]
        changed.append((st, path))

    print(f"Auditing {len(changed)} changed files (merge-base {mb[:8]}..{args.head})")

    errors = []
    warnings = []

    # 1. Forbidden files / build artifacts
    for st, path in changed:
        if st.startswith("D"):
            continue
        for pat, reason in FORBIDDEN_PATTERNS:
            if pat.search(path):
                emit_error(errors, f"Forbidden file in PR ({reason}): {path}", path)
                break

    # 2. Core invariants
    check_xstream(args.head, errors)
    check_category_lists(args.head, errors)

    # 3. XML & localization checks
    xml_changed = [p for st, p in changed if not st.startswith("D") and p.endswith(".xml")]
    strings_changed = [p for p in xml_changed if p.endswith("strings.xml")]
    locale_entries = {}
    touched_string_keys = set()

    for path in xml_changed:
        txt = git_show(args.head, path)
        if txt is None:
            continue
        try:
            root = ET.fromstring(txt)
        except ET.ParseError as e:
            emit_error(errors, f"Invalid XML: {e}", path)
            continue

        if path.endswith("strings.xml"):
            diff_txt = git("diff", "-U0", mb, args.head, "--", path)
            added_keys = set()
            for ln in diff_txt.splitlines():
                if not ln.startswith("+") or ln.startswith("+++"):
                    continue
                m = re.search(r'<string\s+[^>]*name="([^"]+)"[^>]*>(.*)</string>', ln)
                if m:
                    k, raw = m.group(1), m.group(2)
                    added_keys.add(k)
                    touched_string_keys.add(k)
                    stripped = raw.strip()
                    if not (stripped.startswith('"') and stripped.endswith('"')):
                        if re.search(r"(?<!\\)'", raw):
                            emit_error(errors, f"Unescaped apostrophe in string '{k}'", path)

            counts = {}
            entries = {}
            for el in root.findall("string"):
                name = el.attrib.get("name", "")
                counts[name] = counts.get(name, 0) + 1
                entries[name] = "".join(el.itertext())
            for k in sorted(added_keys):
                if counts.get(k, 0) > 1:
                    emit_error(errors, f"Duplicate string resource '{k}'", path)

            for arr in root.findall("string-array"):
                arr_name = arr.attrib.get("name", "")
                if len(arr.findall("item")) == 0:
                    emit_error(errors, f"Empty string-array '{arr_name}'", path)

            locale_entries[path] = entries

    if strings_changed:
        for lp in LOCALES:
            if lp not in locale_entries:
                txt = git_show(args.head, lp)
                if txt:
                    try:
                        root = ET.fromstring(txt)
                        locale_entries[lp] = {
                            el.attrib["name"]: "".join(el.itertext())
                            for el in root.findall("string")
                            if "name" in el.attrib
                        }
                    except ET.ParseError:
                        pass

        base_entries = locale_entries.get(LOCALES[0], {})
        for lp in LOCALES[1:]:
            loc = locale_entries.get(lp, {})
            for k in sorted(touched_string_keys):
                if k in base_entries and k in loc:
                    bf, lf = get_fmts(base_entries[k]), get_fmts(loc[k])
                    if sorted(bf) != sorted(lf):
                        emit_error(
                            errors,
                            f"Format specifier mismatch for '{k}': default={bf} vs {lp}={lf}",
                            lp,
                        )

    # 4. Verify newly added R.string.* / @string/* refs exist
    default_keys = load_all_default_string_keys(args.head)
    total_added_code = 0
    total_added_comments = 0

    for st, path in changed:
        if st.startswith("D") or path.endswith("strings.xml") or path.endswith(".md"):
            continue
        is_code = path.endswith((".java", ".kt"))
        is_xml = path.endswith(".xml")
        if not (is_code or is_xml):
            continue

        diff_txt = git("diff", "-U0", mb, args.head, "--", path)
        full_src = git_show(args.head, path) if (is_code and st == "A") else ""
        has_agpl = "GNU Affero General Public License" in full_src[:1200]
        added_line_idx = 0

        for ln in diff_txt.splitlines():
            if not ln.startswith("+") or ln.startswith("+++"):
                continue
            added_line_idx += 1
            body = ln[1:]
            stripped = body.strip()

            for k in re.findall(r"R\.string\.([a-zA-Z0-9_]+)", body) + re.findall(r"@string/([a-zA-Z0-9_]+)", body):
                if k not in default_keys:
                    emit_error(errors, f"Referenced string resource '{k}' not found in default values/", path)

            if is_code:
                if has_agpl and added_line_idx <= 25:
                    continue
                if not stripped:
                    continue
                if stripped.startswith(("//", "/*", "*", "*/")):
                    total_added_comments += 1
                else:
                    total_added_code += 1

                if ("Fragment" in path or "Dialog" in path) and re.search(r"(?<![.\w])getString\(", body):
                    if re.search(r"IOException|RuntimeException|Exception\(|Dispatchers\.IO|runOnUiThread", body):
                        emit_warning(
                            warnings,
                            f"Bare Fragment.getString() in async/exception path (use CatroidApplication.getAppContext()): {stripped[:90]}",
                            path,
                        )

    # 5. Comment policy check
    total_non_blank = total_added_code + total_added_comments
    if total_non_blank > 0:
        ratio = total_added_comments / total_non_blank
        print(f"Java/Kotlin added lines: code={total_added_code}, comments={total_added_comments} ({ratio:.1%})")
        if total_added_comments >= 20 and ratio > 0.20:
            emit_error(
                errors,
                f"Too many comments added ({total_added_comments} lines, {ratio:.1%}). NewCatroid keeps code comment-free except critical spots.",
            )
        elif total_added_comments >= 5:
            emit_warning(
                warnings,
                f"PR adds {total_added_comments} comment lines ({ratio:.1%}). Please remove non-essential comments.",
            )

    print(f"\nAudit finished: {len(errors)} error(s), {len(warnings)} warning(s)")
    sys.exit(1 if errors else 0)


if __name__ == "__main__":
    main()
