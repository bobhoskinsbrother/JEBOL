#include "c/o/t/r/GC.h"
#include "c/o/t/r/FreeChunk.h"
#include "c/o/t/r/FreeChunkHolder.h"
#include <stdint.h>
#include <stdio.h>

static int fails;

void *teavm_gc_heapAddress;
void *teavm_gc_gcStorageAddress;
void *teavm_gc_cardTable;
int64_t teavm_gc_availableBytes;

void check_mailbox(void);

static void require(int holds, const char *description) {
    if (!holds) {
        fprintf(stderr, "FAILED: %s\n", description);
        fails++;
    }
}

static void check_reused_chunk(void) {
    enum { region = teavm_gc_regionSize };
    static cls_otr_FreeChunk heap[4 * region / sizeof(cls_otr_FreeChunk)];
    cls_otr_FreeChunk *second = heap + 2 * region / sizeof(cls_otr_FreeChunk);
    cls_otr_FreeChunkHolder chunks[] = {{heap}, {second}};
    uint8_t cards[] = {1, 2, 0, 0, 0, 0, 0};
    teavm_gc_heapAddress = heap;
    teavm_gc_availableBytes = sizeof heap;
    teavm_gc_gcStorageAddress = chunks;
    teavm_gc_cardTable = cards;
    sfld_otr_GC_totalChunks = 2;
    heap->fld_classReference = 17;
    heap->fld_size = 6 * region;
    second->fld_size = sizeof *second;
    meth_otr_GC_storeGapsInCardTable();
    require(cards[0] == 5 && cards[1] == 6 && cards[2] == 4,
        "a reused chunk can have a free suffix and marking it preserves the other card bits");
    require(!cards[3] && !cards[4] && !cards[5] && !cards[6],
        "a live object's identity is not a free chunk size, even if it would extend past the heap");
    second->fld_size = 2 * region;
    meth_otr_GC_storeGapsInCardTable();
    require(cards[3] == 4 && cards[4] == 4 && !cards[5] && !cards[6],
        "a free chunk reaching the heap limit marks through the final card");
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
    check_reused_chunk();
    check_mailbox();
    if (fails == 0) puts("Native GC boundary checks passed");
    return fails == 0 ? 0 : 1;
}
