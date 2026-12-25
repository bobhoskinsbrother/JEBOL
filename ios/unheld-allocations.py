import pathlib
import re
import sys

CALLS_THAT_ALLOCATE_NOTHING = {
    "meth_otbcr_CResources_acquireResources": "meth_otbcr_CResources_create",
}
FUNCTION = re.compile(r"^[A-Za-z_][\w* ]*?\b(\w+)\([^;{]*\) \{\n(.*?)^\}", re.S | re.M)
ALLOCATION = re.compile(r"\bmeth_otr_Allocator_allocate\w*\(")
CALL = re.compile(r"\b(meth_\w+)\(")
HOLDS_WHAT_IT_MAKES = "TEAVM_ALLOC_STACK"


def allocates_without_holding(name, body):
    if HOLDS_WHAT_IT_MAKES in body or not ALLOCATION.search(body):
        return False
    harmless = CALLS_THAT_ALLOCATE_NOTHING.get(name)
    after_the_first = body[ALLOCATION.search(body).end():]
    return any(call != harmless for call in CALL.findall(after_the_first))


def main(generated):
    functions = 0
    unheld = []
    for source in sorted(pathlib.Path(generated, "c").rglob("*.c")):
        for name, body in FUNCTION.findall(source.read_text(encoding="utf-8", errors="replace")):
            functions += 1
            if allocates_without_holding(name, body):
                unheld.append(name)
    if functions < 10_000:
        sys.exit(f"only {functions} functions read in {generated}: the generated C has another shape now")
    if unheld:
        sys.exit("A collection can free what these functions have just made, because they allocate, then call on, "
                 "and hold nothing:\n  " + "\n  ".join(unheld))
    print(f"None of {functions} generated functions allocates and calls on without holding what it made")


main(sys.argv[1])
