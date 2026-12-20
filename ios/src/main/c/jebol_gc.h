#pragma once
#include "c/o/t/r/FreeChunk.h"
#include "c/o/t/r/FreeChunkHolder.h"
#include "memory.h"
#include <stdint.h>

static void jebol_mark_gaps(int32_t count) {
    const cls_otr_FreeChunkHolder *chunks = teavm_gc_gcStorageAddress;
    const uint8_t *heap = teavm_gc_heapAddress;
    uint8_t *cards = teavm_gc_cardTable;
    for (int32_t index = 0; index < count; index++) {
        const cls_otr_FreeChunk *chunk = chunks[index].fld_value;
        int64_t start = (const uint8_t *)chunk - heap;
        int64_t end = teavm_gc_availableBytes;
        if (chunk->fld_classReference == 0) {
            end = start + chunk->fld_size;
        } else if (index + 1 < count) {
            end = (const uint8_t *)chunks[index + 1].fld_value - heap;
        }
        if (end > teavm_gc_availableBytes) end = teavm_gc_availableBytes;
        for (int64_t card = start / teavm_gc_regionSize; card <= end / teavm_gc_regionSize; card++) {
            cards[card] |= 4;
        }
    }
}
