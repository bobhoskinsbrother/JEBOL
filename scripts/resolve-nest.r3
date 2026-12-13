REBOL [
	Title: "Resolve Rebol's Siskin nest into a plain spec for pre-make"
	Note: {
		Rebol builds with Siskin, a separate tool that reads make/rebol3.nest
		and drives both the pre-make step and the compiler. Nothing here needs
		the compiler part -- clang can be called directly -- so this reads the
		nest far enough to answer the one question pre-make.r3 asks: which
		source files, which mezzanine files and which configuration options
		this product is made of.

		Three constructs carry all of that. `name: [...]` defines a block,
		`:name` includes one, and `#if condition [...]` guards a piece of it.
		A key that names a list appends, and every other key is a plain value.
	}
]

arguments: system/script/args
if string? arguments [arguments: reduce [arguments]]
change-dir to-rebol-file first arguments
wanted: to word! second arguments
secure [file allow]

nest: load %rebol3.nest

named: make map! []
scan-names: func [block][
	while [not tail? block][
		either all [set-word? first block  block? second block][
			named/(to word! first block): second block
			block: skip block 2
		][	block: next block ]
	]
]
scan-names nest

target-os: to word! fifth arguments
target: make object! [
	platform: select [macos macOS linux Linux] target-os
	macos?:   'macos = target-os
	linux?:   'linux = target-os
	posix?:   true
	system:   make object! [
		platform: none
		build:    make object! [arch: to word! fourth arguments]
	]
]
target/system/platform: target/platform
holds?: func [test][
	case [
		word? :test  [all [in target test  get in target test]]
		paren? :test [to logic! do bind to block! test target]
		true         [false]
	]
]

listed: [
	core-files host-files mezz-base-files mezz-sys-files
	mezz-lib-files mezz-prot-files boot-host-files config
]
spec: make map! []
foreach key listed [spec/:key: copy []]

collect-into: func [into block][
	while [not tail? block][
		case [
			#if = first block [
				if holds? second block [collect-into into third block]
				block: skip block 2
			]
			block? first block [collect-into into first block]
			get-word? first block [
				collect-into into select named to word! first block
			]
			true [append into first block]
		]
		block: next block
	]
]

follow: func [block /local key value][
	while [not tail? block][
		case [
			#if = first block [
				if holds? second block [follow third block]
				block: skip block 2
			]
			get-word? first block [
				value: select named to word! first block
				if block? value [follow value]
			]
			set-word? first block [
				key: to word! first block
				value: second block
				if find [file files] key [key: 'core-files]
				either find listed key [
					case [
						block? value    [collect-into spec/:key value]
						get-word? value [collect-into spec/:key select named to word! value]
						true            [append spec/:key value]
					]
				][	spec/:key: value ]
				block: next block
			]
		]
		block: next block
	]
]

follow nest
follow select named either 'bulk = wanted ['include-rebol-bulk]['include-rebol-core]

spec/root:     clean-path %../
spec/source:   %src/
spec/version:  3.22.5
spec/product:  either 'bulk = wanted ['Bulk]['Core]
spec/os:       target-os
spec/arch:     to word! fourth arguments
spec/compiler: either target-os = 'linux ['gcc]['clang]

text: copy ajoin ["REBOL [Title: {generated " wanted " spec}]" newline]
foreach key [root source version product os arch compiler] [
	repend text [key ": " mold spec/:key newline]
]
foreach key listed [
	repend text [key ": " mold unique spec/:key newline]
]
write to file! third arguments text
print [
	"resolved" wanted "-"
	length? unique spec/core-files "core files,"
	length? unique spec/host-files "host files,"
	length? unique spec/config "options"
]
