#include "c/o/t/r/GC.h"
#include <stdint.h>
#include <stdio.h>

static int fails;

void check_mailbox(void);

static void require(int holds, const char *description) {
    if (!holds) {
        fprintf(stderr, "FAILED: %s\n", description);
        fails++;
    }
}

int main(void) {
    int32_t next_object[] = {12345, 67890, 13579, 24680};
    sfld_otr_GC_freeChunks = 1;
    sfld_otr_GC_currentChunk = next_object;
    sfld_otr_GC_currentChunkLimit = next_object;
    teavm_gc_fixHeap();
    require(next_object[0] == 12345 && next_object[1] == 67890,
        "collecting an exactly filled chunk leaves the next object's header intact");

    next_object[0] = 12345;
    next_object[1] = 67890;
    sfld_otr_GC_currentChunkLimit = next_object + 2;
    teavm_gc_fixHeap();
    require(next_object[0] == 0 && next_object[1] == 2 * sizeof(int32_t),
        "the smallest remaining chunk receives its free header and size");
    require(next_object[2] == 13579 && next_object[3] == 24680,
        "formatting the remaining chunk does not write beyond it");

    next_object[0] = 12345;
    next_object[1] = 67890;
    sfld_otr_GC_freeChunks = 0;
    teavm_gc_fixHeap();
    require(next_object[0] == 12345 && next_object[1] == 67890,
        "a heap with no free chunks is left alone");
    check_mailbox();
    if (fails == 0) puts("Native GC boundary checks passed");
    return fails == 0 ? 0 : 1;
}
