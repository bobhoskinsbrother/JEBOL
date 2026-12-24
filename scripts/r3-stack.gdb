set pagination off
set confirm off
set debuginfod enabled off
set print thread-events off

python
import gdb

CELLS_SHOWN = 4


def number(expression):
    return int(gdb.parse_and_eval(expression))


def name_of(symbol):
    return gdb.parse_and_eval("(char *) Get_Sym_Name(%d)" % symbol).string()


def describe(cell):
    kind = number("VAL_TYPE(DS_VALUE(%d))" % cell)
    name = name_of(kind + 1)
    if name == "integer!":
        return str(number("VAL_INT64(DS_VALUE(%d))" % cell))
    if name == "logic!":
        return "true" if number("VAL_LOGIC(DS_VALUE(%d))" % cell) else "false"
    if name in ("word!", "set-word!", "get-word!", "lit-word!"):
        return name + " " + name_of(number("VAL_WORD_SYM(DS_VALUE(%d))" % cell))
    return name


def show(what):
    top = number("DSP")
    cells = ", ".join(describe(cell) for cell in range(max(top - CELLS_SHOWN + 1, 0), top + 1))
    print("%-48s DSP %d DSF %d [%s]" % ("  " * Shown.depth + what, top - Shown.first, number("DSF") - Shown.first, cells))


class Shown:
    depth = 0
    first = 0


class Left(gdb.FinishBreakpoint):
    def __init__(self, what):
        super().__init__(gdb.newest_frame(), internal=True)
        self.silent = True
        self.what = what

        self.depth = Shown.depth

    def stop(self):
        Shown.depth = self.depth
        if number("DSF") >= Shown.first:
            show("<- " + self.what)
        return False

    def out_of_scope(self):
        Shown.depth = min(Shown.depth, self.depth)


class Entered(gdb.Breakpoint):
    def __init__(self, function):
        super().__init__(function, internal=True)
        self.silent = True
        self.function = function

    def stop(self):
        if number("DSF") < Shown.first:
            self.enabled = False
            return False
        index = number("index") + 1
        what = "%s at %d" % (self.function, index)
        if self.function == "Push_Func":
            what = "Push_Func %s%s" % (name_of(number("word")) if number("word") else "-apply-",
                                       ", keeping the top cell" if number("keep") else "")
        show("-> " + what)
        Left(what)
        Shown.depth += 1
        return False


class ScriptSaysTraceOff(gdb.Breakpoint):
    def stop(self):
        self.enabled = False
        Shown.first = number("PRIOR_DSF(DSF)")
        for function in ("Do_Blk", "Do_Next", "Push_Func"):
            Entered(function)
        return False


ScriptSaysTraceOff("N_trace", internal=True).silent = True
end

run
quit
