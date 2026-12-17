#include "jebol_engine.h"
#include "memory.h"

void jebol_init_heap(int64_t minimum, int64_t maximum) {
    int64_t limit = jebol_engine_heap_limit();
    teavm_initHeap(minimum, limit == 0 ? maximum : limit);
}
