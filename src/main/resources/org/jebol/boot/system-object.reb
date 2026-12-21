reported: system

system: make object! the-declaration

system/product:  reported/product
system/platform: reported/platform
system/version:  reported/version
system/build:    reported/build
system/license:  reported/license
system/codecs:   reported/codecs

system/modules: reported/modules

foreach field [
    datatypes actions natives errors handles structs
    checksums ciphers compressions elliptic-curves filters file-types
][
    set in system/catalog field get in reported/catalog field
]

foreach field [
    boot path home data modules flags script args
    do-arg import debug secure version boot-level result-types
][
    set in system/options field get in reported/options field
]

foreach field [lib sys root][
    set in system/contexts field get in reported/contexts field
]

the-note: system/state/note
system/state: reported/state
system/state/note: the-note
