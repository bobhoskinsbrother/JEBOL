#include <dlfcn.h>
#include <pwd.h>
#include <stdlib.h>

typedef struct passwd *(*jebol_password_lookup)(uid_t);

struct passwd *getpwuid(uid_t uid) {
    static struct passwd fallback;
    static jebol_password_lookup real;
    if (real == NULL) {
        real = (jebol_password_lookup) dlsym(RTLD_NEXT, "getpwuid");
    }
    struct passwd *found = real != NULL ? real(uid) : NULL;
    if (found != NULL) {
        return found;
    }
    const char *home = getenv("HOME");
    fallback.pw_name = "mobile";
    fallback.pw_dir = (char *) (home != NULL ? home : "/");
    fallback.pw_uid = uid;
    return &fallback;
}
