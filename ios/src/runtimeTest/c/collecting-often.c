#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>

enum { ALLOCATIONS_WHILE_STARTING = 20000, FEWEST_COLLECTIONS = 100 };

extern void *sfld_otr_Fiber_current;
extern int jebol_teavm_main(int argc, char **argv);
extern void *jebol_allocate_without_collecting(int32_t size);
extern void jebol_collect_when_asked(void);
extern void meth_otr_GC_collectGarbageImpl(int32_t size);
extern void teavm_gc_fixHeap(void);

static long allocations_between_collections;
static long allocations;
static long collections_while_starting;
static long collections_after_recycle;
static int recycled;

static int main_fiber_holds_arguments(void) {
    return sfld_otr_Fiber_current != NULL;
}

static int is_time_to_collect(void) {
    if (!main_fiber_holds_arguments()) return 0;
    allocations++;
    return (recycled || allocations <= ALLOCATIONS_WHILE_STARTING)
        && allocations % allocations_between_collections == 0;
}

void *meth_otr_GC_alloc(int32_t size) {
    if (is_time_to_collect()) {
        if (recycled) collections_after_recycle++; else collections_while_starting++;
        teavm_gc_fixHeap();
        meth_otr_GC_collectGarbageImpl(size);
    }
    return jebol_allocate_without_collecting(size);
}

void teavm_gc_collectFull(void) {
    recycled = 1;
    jebol_collect_when_asked();
}

static void require_collections(void) {
    if (collections_while_starting < FEWEST_COLLECTIONS || collections_after_recycle < FEWEST_COLLECTIONS) {
        fprintf(stderr, "FAILED: only %ld collections while starting and %ld after RECYCLE, so nothing was checked\n",
            collections_while_starting, collections_after_recycle);
        fflush(stderr);
        _Exit(1);
    }
}

int main(int argc, char **argv) {
    if (argc != 4 || (allocations_between_collections = strtol(argv[1], NULL, 10)) <= 0) {
        fprintf(stderr, "usage: %s <allocations between collections> <script> <root>\n", argv[0]);
        return 2;
    }
    atexit(require_collections);
    argv[1] = argv[0];
    return jebol_teavm_main(argc - 1, argv + 1);
}
