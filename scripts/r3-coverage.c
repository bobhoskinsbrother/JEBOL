#define _GNU_SOURCE
#include <fcntl.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/mman.h>
#include <unistd.h>

#define LARGEST_PROGRAM (16u << 20)
#define UNSEEN __attribute__((no_sanitize_coverage))

extern char __executable_start;
extern ssize_t __real_write(int to, const void *from, size_t length);

static unsigned char *reached;
static unsigned long newly_reached;
static int report = -1;

UNSEEN void __sanitizer_cov_trace_pc(void) {
	uintptr_t block = (uintptr_t)__builtin_return_address(0) - (uintptr_t)&__executable_start;
	if (reached && block < LARGEST_PROGRAM && !reached[block]) {
		reached[block] = 1;
		newly_reached++;
	}
}

UNSEEN __attribute__((constructor)) static void share_what_is_reached(void) {
	const char *path = getenv("R3_COVERAGE");
	const char *report_path = getenv("R3_COVERAGE_REPORT");
	if (!path) return;
	int file = open(path, O_RDWR | O_CREAT | O_CLOEXEC, 0644);
	if (file < 0 || ftruncate(file, LARGEST_PROGRAM)) return;
	void *shared = mmap(NULL, LARGEST_PROGRAM, PROT_READ | PROT_WRITE, MAP_SHARED, file, 0);
	close(file);
	if (report_path) report = open(report_path, O_WRONLY | O_CREAT | O_APPEND | O_CLOEXEC, 0644);
	if (shared != MAP_FAILED) reached = shared;
}

UNSEEN ssize_t __wrap_write(int to, const void *from, size_t length) {
	static const char marker[] = "#MUT# ";
	const char *found = report < 0 ? NULL : memmem(from, length, marker, sizeof marker - 1);
	if (found) {
		char line[64];
		long number = strtol(found + sizeof marker - 1, NULL, 10);
		int size = snprintf(line, sizeof line, "%ld %lu\n", number, newly_reached);
		newly_reached = 0;
		if (number > 0 && __real_write(report, line, size) != size) report = -1;
	}
	return __real_write(to, from, length);
}
