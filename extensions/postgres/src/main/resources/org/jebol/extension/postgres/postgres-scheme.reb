;; Rebol-Postgres 0.1.1, https://github.com/Oldes/Rebol-Postgres
;; Copyright (C) 2025 Oldes. MIT licensed: see Rebol-Postgres-LICENSE.txt
;; Edited for JEBOL: the extension's commands speak the protocol, so what
;; built and read its messages is gone. These faults are mended: NOTIFY sent
;; " out " for every payload, a callback given as a function was called where
;; it was only looked at, the url's path was not taken as the database, and
;; decode=basic read false as none and trimmed every text. A column whose name
;; is no word failed the whole query with row=map; its key is now a string.

system/options/log/postgres: 2

parse-query-params: func [
	"Parse URL query string into a map"
	q [any-type!]
	/local m s part k v eq
][
	m: make map! 8
	if any [none? q empty? s: form q] [return m]
	foreach part split s #"&" [
		either eq: find part #"=" [
			k: copy/part part eq
			v: copy next eq
		][
			k: part
			v: "true"
		]
		if all [k not empty? k] [
			put m to word! k v
		]
	]
	m
]

parse-timeout-seconds: func [
	"Parse timeout seconds (integer >= 0); returns none on invalid"
	s [any-type!]
	/local v n
][
	if none? s [return none]
	v: trim form s
	if empty? v [return none]
	n: attempt [to integer! v]
	if any [none? n n < 0] [return none]
	n
]

parse-trace-flag: func [
	"Parse a boolean-ish query flag"
	s [any-type!]
	/local v
][
	v: lowercase trim form any [s ""]
	any [
		v = "1"
		v = "true"
		v = "on"
		v = "yes"
		v = "trace"
	]
]

parse-log-level: func [
	"Parse log level integer (returns none if invalid)"
	s [any-type!]
	/local v n
][
	if none? s [return none]
	v: trim form s
	if empty? v [return none]
	n: attempt [to integer! v]
	if any [none? n n < 0 n > 9] [return none]
	n
]

pg-quote-ident: func [
	"Quote SQL identifier (e.g. channel name) if needed"
	s [string!]
	/local safe out allowed
][
	allowed: charset [
		#"a" - #"z"
		#"A" - #"Z"
		#"0" - #"9"
		#"_"
		#"$"
	]
	safe: parse s [some allowed]
	either safe [
		s
	][
		out: copy s
		replace/all out {"} {""}
		rejoin [{"} out {"}]
	]
]

pg-quote-literal: func [
	"Quote SQL string literal"
	s [string!]
	/local out
][
	out: copy s
	replace/all out {'} {''}
	rejoin ["'" out "'"]
]

listen: func [
	"LISTEN on a channel and register a handler"
	pg [port!]
	channel [string!]
	handler [any-type!]
	/local ctx handlers
][
	unless open? pg [cause-error 'Access 'not-open pg/spec/ref]
	ctx: pg/extra
	unless ctx/notify-handlers [ctx/notify-handlers: make map! 20]
	handlers: any [select ctx/notify-handlers channel copy []]
	if none? find/only handlers :handler [append/only handlers :handler]
	put ctx/notify-handlers channel handlers
	scheme-watch ctx/db pg
	write pg ajoin ["LISTEN " pg-quote-ident channel ";"]
	pg
]

unlisten: func [
	"UNLISTEN a channel (and unregister local handlers)"
	pg [port!]
	channel [string!]
	/local ctx
][
	unless open? pg [cause-error 'Access 'not-open pg/spec/ref]
	ctx: pg/extra
	if all [ctx/notify-handlers select ctx/notify-handlers channel] [
		remove/key ctx/notify-handlers channel
	]
	write pg ajoin ["UNLISTEN " pg-quote-ident channel ";"]
	pg
]

notify: func [
	"Send a NOTIFY"
	pg [port!]
	channel [string!]
	payload [string!]
][
	unless open? pg [cause-error 'Access 'not-open pg/spec/ref]
	write pg ajoin [
		"NOTIFY " pg-quote-ident channel ", " pg-quote-literal payload ";"
	]
	pg
]

cancel: func [
	"Cancel the query that is running (if any)"
	pg [port!]
][
	unless port? :pg [cause-error 'Script 'invalid-arg reduce ['cancel pg]]
	unless open? pg [return false]
	scheme-cancel pg/extra/db
]

parse-row-mode: func [
	"Parse row option into one of: flat/block/map"
	s [any-type!]
	/local val
][
	val: lowercase trim form any [s ""]
	switch/default val [
		""      ['flat]
		"flat"  ['flat]
		"block" ['block]
		"map"   ['map]
	]['flat]
]

parse-decode-mode: func [
	"Parse decode option into one of: off/basic"
	s [any-type!]
	/local val
][
	val: lowercase trim form any [s ""]
	switch/default val [
		""      ['off]
		"off"   ['off]
		"basic" ['basic]
	]['off]
]

decode-basic-value: func [
	"Convert a text-format field value based on type OID"
	oid [integer!]
	val [any-type!]
	/local tmp
][
	if none? val [return none]
	if not string? val [val: form val]
	switch/default oid [
		16 [ ; bool
			not none? find ["t" "true" "1"] val
		]
		20 21 23 [ ; int8/int2/int4
			any [attempt [to integer! val] val]
		]
		700 701 1700 [ ; float4/float8/numeric
			any [attempt [to decimal! val] val]
		]
		1082 [ ; date
			any [attempt [to date! val] val]
		]
	][
		val
	]
]

shape-rows: func [
	"Shape + optionally decode collected rows"
	ctx [object!]
	/local mode decode cols rows-out names row out-row i col oid row-map n
][
	mode: any [all [ctx/options select ctx/options 'row-mode] 'flat]
	decode: any [all [ctx/options select ctx/options 'decode] 'off]
	cols: ctx/RowDescription

	; Build a list of column names (aligned with row values).
	names: collect [
		foreach col cols [keep col/1]
	]

	rows-out: make block! length? ctx/Data
	foreach row ctx/Data [
		out-row: row
		if decode = 'basic [
			out-row: copy row
			i: 0
			foreach v out-row [
				++ i
				col: pick cols i
				oid: any [all [col integer? col/4 col/4] 0]
				change at out-row i decode-basic-value oid v
			]
		]
		switch mode [
			block [
				append/only rows-out out-row
			]
			map [
				row-map: make map! (2 * length? names)
				i: 0
				foreach n names [
					++ i
					put row-map any [attempt [to word! n] n] pick out-row i
				]
				append/only rows-out row-map
			]
			flat [
				; Legacy output: flatten all values into one block.
				append rows-out out-row
			]
		]
	]
	rows-out
]

shape-row: func [
	"Shape + optionally decode a single row"
	ctx [object!]
	row [block!]
	/local mode decode cols names out-row i col oid row-map n
][
	mode: any [all [ctx/options select ctx/options 'row-mode] 'flat]
	decode: any [all [ctx/options select ctx/options 'decode] 'off]
	cols: ctx/RowDescription

	; Build a list of column names (aligned with row values).
	names: collect [
		foreach col cols [keep col/1]
	]

	out-row: row
	if decode = 'basic [
		out-row: copy row
		i: 0
		foreach v out-row [
			++ i
			col: pick cols i
			oid: any [all [col integer? col/4 col/4] 0]
			change at out-row i decode-basic-value oid v
		]
	]

	switch mode [
		block [out-row]
		map [
			row-map: make map! (2 * length? names)
			i: 0
			foreach n names [
				++ i
				put row-map any [attempt [to word! n] n] pick out-row i
			]
			row-map
		]
		flat [
			; For streaming, return the row values (not nested).
			out-row
		]
	]
]

reset-result-state: func [
	"Reset ctx fields used to accumulate a single request result"
	ctx [object!]
][
	ctx/error: none
	ctx/CommandComplete: none
	ctx/last-error: none
	ctx/last-result: none
	ctx/PortalSuspended?: false
	ctx/notices: copy []
	ctx/Data: copy []
	ctx/RowDescription: copy []
]

invoke-callback: func [
	"Invoke callback (supports func!, :fn, or 'fn)"
	cb  [any-type!]
	arg [any-type!]
	/local fn
][
	if none? :cb [return none]
	fn: case [
		function? :cb [:cb]
		any [word? :cb get-word? :cb] [
			; `get` retrieves the value without invoking it.
			try [get cb]
		]
		'else [none]
	]
	if function? :fn [
		try [fn :arg]
	]
]

build-result: func [
	"Build a stable result map from current ctx state"
	ctx [object!]
	/local cols rt rows result tag row-count parts
][
	cols: collect [
		foreach col ctx/RowDescription [
			keep compose/only #[
				name: (col/1)
				table-oid: (col/2)
				attr-number: (col/3)
				type-oid: (col/4)
				type-size: (col/5)
				type-mod: (col/6)
				format: (col/7)
			]
		]
	]
	rt: scheme-runtime ctx/db
	rows: shape-rows ctx
	tag: ctx/CommandComplete
	row-count: none
	if all [tag string? tag not empty? tag] [
		; Best-effort parse of rowcount from CommandComplete tag.
		; Common forms: "SELECT 123", "UPDATE 7", "DELETE 4", "INSERT 0 9"
		parts: split tag #" "
		if all [2 <= length? parts integer? attempt [to integer! last parts]] [
			row-count: to integer! last parts
		]
	]
	; Build via key/value reduction to avoid compose/map literal edge-cases
	; across different Rebol builds used in CI.
	result: make map! reduce [
		'rows       rows
		'columns    cols
		'command-tag tag
		'row-count  row-count
		'notices    ctx/notices
		'runtime    rt
		'row-mode   select ctx/options 'row-mode
		'decode     select ctx/options 'decode
		'more?      to logic! ctx/PortalSuspended?
	]
	ctx/last-result: result
	result
]

keep-answer: func [
	"Keep what the server sent for one request, or for one part of it"
	ctx [object!]
	answer [block!]
][
	ctx/error: answer/1
	unless empty? answer/2 [ctx/RowDescription: answer/2]
	append ctx/Data answer/3
	ctx/CommandComplete: answer/4
	ctx/PortalSuspended?: answer/5
	append ctx/notices answer/6
	if map? ctx/error [
		sys/log/error 'POSTGRES any [select ctx/error 'message "Malformed error message"]
	]
	foreach notice answer/6 [
		sys/log/info 'POSTGRES ["NOTICE:" select notice 'message]
	]
]

encode-params: func [
	"Parameter values as the server's text (or none for NULL)"
	params [any-type!]
][
	params: any [params copy []]
	unless block? params [params: to block! params]
	collect [
		foreach v params [
			keep case [
				none? v [none]
				logic? v [either v ["t"]["f"]]
				'else [form v]
			]
		]
	]
]

refuse: func [ctx [object!] message [string!]][
	ctx/error: make map! reduce ['message message]
	cause-error 'Access 'Protocol ctx/error
]

make-request: function [
	"Check a write request and turn it into the form the commands take"
	ctx [object!]
	data [string! word! block!]
][
	case [
		string? data [reduce ['query data]]
		word? data [
			if data = 'TERMINATE [return [terminate]]
			[sync]
		]
		'else [
			switch/default first data [
				PREPARE [
					unless any [word? second data string? second data] [
						refuse ctx "PREPARE expects statement name as second item"
					]
					unless string? third data [refuse ctx "PREPARE expects SQL string as third item"]
					oids: any [fourth data copy []]
					if oids = 'none [oids: copy []]
					unless block? oids [oids: to block! oids]
					reduce ['prepare form second data third data collect [foreach oid oids [keep to integer! oid]]]
				]
				DEALLOCATE [
					unless any [word? second data string? second data] [
						refuse ctx "DEALLOCATE expects statement name as second item"
					]
					reduce ['deallocate form second data]
				]
				EXEC [
					unless string? second data [refuse ctx "EXEC expects SQL string as second item"]
					reduce ['exec second data encode-params third data]
				]
				EXECUTE [
					unless any [word? second data string? second data] [
						refuse ctx "EXECUTE expects statement name as second item"
					]
					reduce ['execute form second data encode-params third data]
				]
				CURSOR [
					unless any [word? second data string? second data] [
						refuse ctx "CURSOR expects cursor id as second item"
					]
					unless string? third data [refuse ctx "CURSOR expects SQL string as third item"]
					rows: to integer! any [fifth data 100]
					put ctx/cursors to word! form second data rows
					reduce ['cursor form second data third data encode-params fourth data rows]
				]
				FETCH [
					unless any [word? second data string? second data] [
						refuse ctx "FETCH expects cursor id as second item"
					]
					unless rows: select ctx/cursors to word! form second data [
						refuse ctx ajoin ["Unknown cursor id: " form second data]
					]
					reduce ['fetch form second data rows]
				]
				CLOSE-CURSOR [
					unless any [word? second data string? second data] [
						refuse ctx "CLOSE-CURSOR expects cursor id as second item"
					]
					unless select ctx/cursors to word! form second data [
						refuse ctx ajoin ["Unknown cursor id: " form second data]
					]
					remove/key ctx/cursors to word! form second data
					reduce ['close-cursor form second data]
				]
			][
				refuse ctx ajoin ["Unsupported write block form: " mold data]
			]
		]
	]
]

request-later: func [
	"Queue a request whose callbacks run while the script waits on the port"
	port [port!]
	stream? [logic!]
	data
	on-row on-done on-complete on-error
	max-rows [integer!]
	/local ctx req request
][
	ctx: port/extra
	request: make-request ctx data
	ctx/next-req-id: ctx/next-req-id + 1
	req: make object! [
		id: none
		status: 'pending
		data: none
		stream?: false
		row-index: 0
		max-rows: 0
		on-row: none
		on-done: none
		on-complete: none
		on-error: none
		result: none
		error: none
	]
	req/id: ctx/next-req-id
	req/data: data
	req/stream?: stream?
	req/max-rows: max-rows
	req/on-row: :on-row
	req/on-done: :on-done
	req/on-complete: :on-complete
	req/on-error: :on-error
	put ctx/requests req/id req
	scheme-request-later ctx/db port req/id request either string? data [max-rows][0]
	req
]

continue-request: function [
	"Give a request what has arrived for it, and finish it with its last part"
	ctx [object!]
	id [integer!]
	last? [logic!]
	answer [block!]
][
	unless req: select ctx/requests id [exit]
	either req/row-index = 0 [reset-result-state ctx][ctx/error: none]
	rows: answer/3
	if all [req/stream? not none? :req/on-row] [
		answer/3: copy []
	]
	keep-answer ctx answer
	if all [req/stream? not none? :req/on-row] [
		foreach row rows [
			req/row-index: req/row-index + 1
			invoke-callback :req/on-row shape-row ctx row
		]
	]
	unless last? [exit]
	remove/key ctx/requests id
	either ctx/error [
		req/status: 'error
		req/error: ctx/error
		ctx/last-error: ctx/error
		invoke-callback :req/on-error ctx/error
	][
		req/status: 'done
		req/result: build-result ctx
		invoke-callback :req/on-done req/result
		invoke-callback :req/on-complete req/result
	]
]

deliver-arrivals: function [
	"Run the callbacks of what has arrived"
	port [port!]
][
	unless ctx: port/extra [exit]
	foreach item scheme-collect ctx/db [
		either map? item [
			invoke-callback :ctx/notify-any item
			handlers: select ctx/notify-handlers item/channel
			if block? handlers [
				foreach h copy handlers [invoke-callback :h item]
			]
		][
			continue-request ctx item/1 item/2 item/3
		]
	]
]

sys/make-scheme [
	name: 'postgres
	title: "POSTGRES Protocol"
	spec: make system/standard/port-spec-net [port: 5432 timeout: 15]
	awake: func [event][
		if event/type = 'read [deliver-arrivals event/port]
		true
	]
	actor: [
		open: func [
			port [port!]
			/local spec params ctx db log-level ref
		][
			if port/extra [return port]
			spec: port/spec
			params: parse-query-params spec/query
			ref: as url! ajoin [spec/scheme "://" select spec 'user #"@" spec/host #":" spec/port]
			db: scheme-open reduce [
				select spec 'user
				select spec 'pass
				spec/host
				spec/port
				ajoin [any [spec/path ""] any [select spec 'target ""]]
				spec/query
			] ref
			;; `ref` is used in logging and errors
			;; reconstruct it so password is not visible!
			spec/ref: ref
			if map? db [
				sys/log/error 'POSTGRES select db 'message
				cause-error 'Access 'Protocol db
			]
			log-level: parse-log-level select params 'log
			if integer? :log-level [system/options/log/postgres: log-level]
			port/extra: ctx: make object! [
				db: none
				options: none
				error: none
				last-error: none
				last-result: none
				next-req-id: 0
				requests: make map! 10
				notices: copy []
				RowDescription: copy []
				Data: copy []
				CommandComplete: none
				PortalSuspended?: false
				cursors: make map! 10
				notify-handlers: make map! 20
				notify-any: none
			]
			ctx/db: db
			ctx/options: make map! reduce [
				'row-mode parse-row-mode select params 'row
				'decode parse-decode-mode select params 'decode
				'query-timeout parse-timeout-seconds any [select params 'query-timeout select params 'query_timeout]
				'trace? parse-trace-flag any [select params 'trace select params 'debug]
			]
			port/state: 'READY
			port
		]

		open?: func [port [port!]][
			to logic! all [port/extra scheme-open? port/extra/db]
		]

		close: func [port [port!]][
			if port/extra [
				sys/log/debug 'POSTGRES "Closing connection."
				close port/extra/db
				port/extra: port/state: none
			]
			port
		]

		write: func [
			port [port!]
			data [string! word! block!]
			/local ctx on-complete max-rows request answer
		][
			unless open? port [
				cause-error 'Access 'not-open port/spec/ref
			]
			ctx: port/extra
			if all [block? data 'ASYNC-STREAM = first data] [
				on-complete: none
				max-rows: 0
				either integer? sixth data [
					max-rows: sixth data
				][
					on-complete: sixth data
					if integer? seventh data [max-rows: seventh data]
				]
				return request-later port true second data third data fourth data on-complete fifth data max-rows
			]
			if all [block? data 'ASYNC = first data] [
				return request-later port false second data none third data none fourth data 0
			]
			reset-result-state ctx
			request: make-request ctx data
			if request = [terminate] [
				lib/close port
				return port
			]
			if ctx/options/trace? [
				sys/log/debug 'POSTGRES ["Client->" as-yellow mold request]
			]
			answer: scheme-request ctx/db request any [ctx/options/query-timeout port/spec/timeout]
			unless answer [
				cause-error 'Access 'Timeout port/spec/ref
			]
			keep-answer ctx answer
			if ctx/error [
				ctx/last-error: ctx/error
				cause-error 'Access 'Protocol ctx/error
			]
			if any [ctx/PortalSuspended? ctx/CommandComplete] [build-result ctx]
		]

		read: func [port [port!]][
			unless open? port [
				cause-error 'Access 'not-open port/spec/ref
			]
			port
		]
	]
]
