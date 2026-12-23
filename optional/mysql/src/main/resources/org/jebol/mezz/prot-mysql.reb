REBOL [
	Name:     mysql
	Type:     module
	Options: [delay]
	Exports: [connect-sql send-sql sql-escape to-sql-binary to-sql mysql-map-rebol-values]
	Version: 2.1.0
	Title:   "MySQL Protocol"
	File:     https://raw.githubusercontent.com/Oldes/Rebol3/master/src/mezz/prot-mysql.reb
	Authors: [
		"Nenad Rakocevic / SOFTINNOV <mysql@softinnov.com>"
		"Shixin Zeng <szeng@atronixengineering.com>"
		"Oldes"
	]
	Web: http://softinnov.org/rebol/mysql.shtml
	Date: 27-May-2020
	History: [
		1.3.1 "Nenad Rakocevic" "Rebol2 original version"
		2.0.0 "Shixin Zeng"     "Rebol3 async version"
		2.1.0 "Oldes"           "Including it in Rebol3 source code as a module"
	]
	References: [
		http://softinnov.org/rebol/mysql.shtml
		https://github.com/zsx/mysql-r3
	]
	Notes: {
		Old "native_password" authentication is required so far (with MySQL 8.0).
		For details how to enable it see: https://stackoverflow.com/a/50131831/494472

		`mysql://` sends everything unencrypted. `mysqls://` encrypts the connection
		before it signs in, and checks the server's certificate.

		Settings in the port's spec:
			max-content    the longest answer to one command, in bytes
			multi-queries  true to allow several statements in one query
	}
]

append system/options/log [mysql: 1]

mysql-driver: make object! [
	sql-buffer: make string! 1024
	not-squote: complement charset "'"
	not-dquote: complement charset {"}

	copy*:		get in system/contexts/lib 'copy
	insert*:	get in system/contexts/lib 'insert
	close*:		get in system/contexts/lib 'close

	std-header-length: 4
	std-comp-header-length:	3
	end-marker: 254
	seed-size: 20
	most-columns: 4096
	utf8mb4: 45
	no-backslash-escapes: 512
	quotes-by-doubling?: false ;= true when the server takes a backslash in a string as it is

	change-type-handler: none
;------ Internals --------

	defs: compose/deep [
		cmd [
			sleep			0
			quit			1
			init-db			2
			query			3
			field-list		4
			create-db		5
			drop-db			6
			reload			7
			shutdown		8
			statistics		9
			;process-info	10
			;connect		11
			process-kill	12
			debug			13
			ping			14
			;time			15
			;delayed-insert	16
			change-user		17
		]
		refresh [
			grant		1	; Refresh grant tables
			log			2	; Start on new log file
			tables		4	; Close all tables 
			hosts		8	; Flush host cache
			status		16	; Flush status variables
			threads		32	; Flush status variables
			slave		64	; Reset master info and restart slave thread
			master		128 ; Remove all bin logs in the index
		]					; and truncate the index
		types [
			0		decimal
			1		tiny
			2		short
			3		long
			4		float
			5		double
			6		null
			7		timestamp
			8		longlong
			9		int24
			10		date
			11		time
			12		datetime
			13		year
			14		newdate
			15		var-char
			16		bit
			246		new-decimal
			247		enum
			248		set
			249		tiny-blob
			250		medium-blob
			251		long-blob
			252		blob
			253		var-string
			254		string
			255		geometry
		]
		flag [
			not-null		1		; field can't be NULL
			primary-key		2		; field is part of a primary key
			unique-key 		4		; field is part of a unique key
			multiple-key	8		; field is part of a key
			blob			16
			unsigned		32
			zero-fill		64
			binary			128
			enum			256		; field is an enum
			auto-increment	512		; field is a autoincrement field
			timestamp		1024	; field is a timestamp
			set				2048	; field is a set
			num				32768	; field is num (for tcp-ports)
		]
		client [
			long-password		1		; new more secure passwords
			found-rows			2		; Found instead of affected rows
			long-flag			4		; Get all column flags
			connect-with-db		8		; One can specify db on connect
			no-schema			16		; Don't allow db.table.column
			compress			32		; Can use compression protcol
			odbc				64		; Odbc tcp-port
			local-files			128		; Can use LOAD DATA LOCAL
			ignore-space		256		; Ignore spaces before '('
			protocol-41			512		; Use new protocol (was "Support the mysql_change_user()")
			interactive			1024	; This is an interactive tcp-port
			ssl					2048	; Switch to SSL after handshake
			ignore-sigpipe		4096	; IGNORE sigpipes
			transactions		8196	; Client knows about transactions
			reserved			16384	; protocol 4.1 (old flag)
			secure-connection	32768	; use new hashing algorithm
			multi-queries		65536	; enable/disable multiple queries support
			multi-results		131072	; enable/disable multiple result sets
			ps-multi-results	(shift 1 18)	; multiple result sets in PS-protocol
			plugin-auth			(shift 1 19) ; Client supports plugin authentication
			ssl-verify-server-cert	(shift 1 30)
			remember-options		(shift 1 31)
		]
	]

	locals-class: make object! [
	;--- Internals (do not touch!)---
		seq-num: 0
		last-status:
		stream-end?:		;Should an immediate READ be following this packet?
		more-results?: false
		expecting: none
		packet-len: 0
		last-activity: now/precise
		next-packet-length: 0
		received: 0 ;bytes that have come since the last command was sent
		current-cmd:
		state:
		packet-state: none
		o-buf:
		buf: make binary! 4 ; what has come of the packet, which may be in several parts
		current-result: none ;current result set
		results: copy [] ;all result sets in current send-sql, there could be multiple results if more queries were sent in one call
		result-options: none
		current-cmd-data: none
		query-start-time: none
	;-------
		auto-commit: on		; not used, just reserved for /Command compatibility.
		delimiter: #";"
		newlines?: value? 'new-line
		last-insert-id: make block! 1
		affected-rows: 0
		init:
		protocol:
		version:
		thread-id:
		crypt-seed:
		capabilities:
		error-code:
		error-msg:
		conv-list: 
		character-set:
		server-status:
		seed-length:
		auth-v11: none
	]

	result-class: make object! [
		query-start-time: 0
		query-finish-time: 0
		n-columns:
		affected-rows:
		warnings: 0
		server-status: 0
		last-insert-id: 0
		rows: make block! 1
		columns: make block! 1
	]

	result-option-class: make object! [
		named?: off
		auto-conv?: on
		flat?: off
		newlines?: off
		verbose?: off
	]

	column-class: make object! [
		table: name: length: type: flags: decimals: none
		catalog: db: org_table: org_name: charsetnr: length: default: none
	]
	
	month: [ "Jan" "Feb" "Mar" "Apr" "May" "Jun" "Jul"
		 "Aug" "Sep" "Oct" "Nov" "Dec" ]
	my-to-date: func [v	/local mm dd yy][
		any [
			attempt [
				yy: copy*/part v 4
				mm: copy*/part skip v 5 2
				dd: copy*/part skip v 8 2
				either (to-integer mm) <> 0 [
					to date! rejoin [dd "-" month/(to-integer mm) "-" yy]
				][
					to date! rejoin ["01-Jan-"yy]
				]
			] 
			1-jan-0000
		]
	]
	my-to-datetime: func [v /local mm dd yy h m][
		any [
			attempt [
				yy: copy*/part v 4
				mm: copy*/part skip v 5 2
				dd: copy*/part skip v 8 2
				
				h: copy*/part skip v 11 2
				m: copy*/part skip v 14 2
				either (to-integer mm) <> 0 [
					to date! rejoin [dd "-" month/(to-integer mm) "-" yy "/" h ":" m]
				][
					to date! rejoin ["01-Jan-" yy "/" h ":" m]
				] 
			]
			1-jan-0000/00:00
		]
	]
	
	
	conv-model: [
		decimal			[to decimal! to string!]
		tiny			[to integer! to string!]
		short			[to integer! to string!]
		long			[to integer! to string!]
		float			[to decimal! to string!]
		double			[to decimal! to string!]
		null			[to string!]
		timestamp		[to string!]
		longlong		[to integer! to string!]
		int24			[to integer! to string!]
		date			[my-to-date to string!]
		time			[to time! to string!]
		datetime		[my-to-datetime to string!]
		year			[to integer! to string!]
		newdate			[to string!]
		var-char		[to string!]
		bit				none
		new-decimal		[to decimal! to string!]
		enum			[to string!]
		set				[to string!]
		tiny-blob		none
		medium-blob		none
		long-blob		none
		blob			none
		tiny-text		[to string!]
		medium-text		[to string!]
		long-text		[to string!]
		text			[to string!]
		var-string		[to string!]
		string			[to string!]
		geometry		[to string!]
	]

	set 'change-type-handler func [p [port!] type [word!] blk [block!]][
		head change/only next find p/extra/conv-list type blk
	]
	
	convert-types: func [
		p [port!]
		rows [block!] 
		/local row i convert-body action cols col conv-func tmp
	][
		;;log-debug 'MySQL["converting types"]
		cols: p/extra/current-result/columns
		convert-body: make block! 1
		action: [if tmp: pick row (i)]
		foreach col cols [
			i: index? find cols col
			if 'none <> conv-func: select p/extra/conv-list col/type [
				;;log-debug 'MySQL["conv-func:" mold conv-func "for" col/type]
				append convert-body append/only compose action head
					insert* at compose [change at row (i) :tmp] 5 conv-func
			]
		]
		;;log-debug 'MySQL["convert-body:" mold convert-body]
		if not empty? convert-body [
			either p/extra/result-options/flat? [
				while [not tail? rows][
					row: rows
					do convert-body
					rows: skip rows length? cols
				]
			][
				foreach row rows :convert-body
			]
		]
	]
	
	decode: func [int [integer!] /features /flags /type /local list name value][
		either type [
			any [select defs/types int 'unknown]
		][
			list: make block! 10
			foreach [name value] either flags [defs/flag][defs/client][
				if value = (int and value) [append list :name]	
			]
			list
		]
	]
	
	encode-refresh: func [blk [block!] /local total name value][
		total: 0
		foreach name blk [
			either value: select defs/refresh :name [
				total: total + value
			][
				net-error reform ["Unknown argument:" :name]
			]
		]
		total
	]

	sql-chars: charset sql-want: {^(00)^/^-^M^(08)'"\}
	sql-no-chars: complement sql-chars
	sql-name-chars: charset [#"a" - #"z" #"A" - #"Z" #"0" - #"9" "_$."]
	escaped: make map! [
		#"^(00)"	"\0"
		#"^/" 		"\n"
		#"^-" 		"\t"
		#"^M" 		"\r"
		#"^(08)" 	"\b"
		#"'" 		"\'"
		#"^""		{\"}
		#"\" 		"\\"
	]

	set 'sql-escape func [value [string!] /local c][
		if quotes-by-doubling? [return replace/all value "'" "''"]
		parse value [
			any [
				c: sql-chars (c: change/part c select escaped c/1 1) :c 
				| sql-no-chars
			]
		]
		value
	]

	set 'to-sql-binary func [value [binary!] /local i m][
		m: make string! 10 + (2 * length? value) ;preallocate space for better performance
		append m "_binary 0x"
		forall value [
			i: to integer! first value
			append m pickz "0123456789ABCDEF" (i // 16)
			append m pickz "0123456789ABCDEF" (i % 16)
		]
		m
	]

	set 'to-sql func [value /local res][
		switch/default type?/word value [
			none!	["NULL"]
			date!	[
				rejoin ["'" value/year "-" value/month "-" value/day
					either value: value/time [
						rejoin [" " value/hour	":" value/minute ":" value/second]
					][""] "'"
				]
			]
			time!	[join "'" [value/hour ":" value/minute ":" value/second "'"]]
			money!	[head remove find mold value "$"]
			string!	[join "'" [sql-escape copy* value "'"]]
			binary!	[to-sql-binary value]
			block!	[
				if empty? value: reduce value [return "()"]
				res: append make string! 100 #"("
				forall value [repend res [to-sql value/1 #","]]
				head change back tail res #")"
			]
			integer! decimal! logic! [form value]
			word!	[either parse form value [some sql-name-chars][form value][to-sql form value]]
		][
			to-sql form value
		]
	]
	
	set 'mysql-map-rebol-values func [data [block!] /local args sql mark][
		args: reduce next data
		sql: copy* pick data 1
		mark: sql
		while [mark: find mark #"?"][
			mark: insert* remove mark either tail? args ["NULL"][to-sql args/1]
			if not tail? args [args: next args]
		]
		;log-debug 'MySQL sql
		sql
	]
	
	show-server: func [obj [object!]][
		log-debug 'MySQL[														newline
			"----- Server ------" 									newline
			"Version:"					obj/version					newline
			"Protocol version:"			obj/protocol 				newline
			"Thread ID:" 				obj/thread-id 				newline
			"Crypt Seed:"				obj/crypt-seed				newline
			"Capabilities:"				mold decode/features 		obj/capabilities 		newline
			"Seed length:"				obj/seed-length 			newline
			"-------------------"
		]	
	]

;------ Encryption support functions ------

	scrambler: make object! [
		to-pair: func [value [integer!]][system/words/to-pair reduce [value 1]]
		xor-pair: func [p1 p2][to-pair p1/x xor p2/x]
		or-pair: func [p1 p2][to-pair p1/x or p2/x]
		and-pair: func [p1 p2][to-pair p1/x and p2/x]
		remainder-pair: func [val1 val2 /local new][
			val1: either negative? val1/x [abs val1/x + 2147483647.0][val1/x]
			val2: either negative? val2/x [abs val2/x + 2147483647.0][val2/x]
			to-pair to-integer val1 % val2
		]
		floor: func [value][
			value: to-integer either negative? value [value - .999999999999999][value]
			either negative? value [complement value][value]
		]

		hash-v9: func [data [string!] /local nr nr2 byte][
			nr: 1345345333x1
			nr2: 7x1
			foreach byte data [
				if all [byte <> #" " byte <> #"^-"][
					byte: to-pair to-integer byte
					nr: xor-pair nr (((and-pair 63x1 nr) + nr2) * byte) + (nr * 256x1)
					nr2: nr2 + byte
				]
			]
			nr
		]

		hash-v10: func [data [string!] /local nr nr2 adding byte][
			nr: 1345345333x1
			adding: 7x1
			nr2: to-pair to-integer #12345671
			foreach byte data [
				if all [byte <> #" " byte <> #"^-"][
					byte: to-pair to-integer byte
					nr: xor-pair nr (((and-pair 63x1 nr) + adding) * byte) + (nr * 256x1)
					nr2: nr2 + xor-pair nr (nr2 * 256x1)
					adding: adding + byte
				]
			]
			nr: and-pair nr to-pair to-integer #7FFFFFFF
			nr2: and-pair nr2 to-pair to-integer #7FFFFFFF
			reduce [nr nr2]
		]

		crypt-v9: func [data [string!] seed [string!] /local
			new max-value clip-max hp hm nr seed1 seed2 d b i
		][
			new: make string! length? seed
			max-value: to-pair to-integer #01FFFFFF
			clip-max: func [value][remainder-pair value max-value]
			hp: hash-v9 seed
			hm: hash-v9 data	
			nr: clip-max xor-pair hp hm
			seed1: nr
			seed2: nr / 2x1

			foreach i seed [
				seed1: clip-max ((seed1 * 3x1) + seed2)
				seed2: clip-max (seed1 + seed2 + 33x1)
				d: seed1/x / to-decimal max-value/x
				append new to-char floor (d * 31) + 64
			]
			new
		]

		crypt-v10: func [data [string!] seed [string!] /local
			new max-value clip-max pw msg seed1 seed2 d b i
		][
			new: make string! length? seed
			max-value: to-pair to-integer #3FFFFFFF
			clip-max: func [value][remainder-pair value max-value]
			pw: hash-v10 seed
			msg: hash-v10 data	

			seed1: clip-max xor-pair pw/1 msg/1
			seed2: clip-max xor-pair pw/2 msg/2

			foreach i seed [
				seed1: clip-max ((seed1 * 3x1) + seed2)
				seed2: clip-max (seed1 + seed2 + 33x1)
				d: seed1/x / to-decimal max-value/x
				append new to-char floor (d * 31) + 64
			]		
			seed1: clip-max (seed1 * 3x1) + seed2
			seed2: clip-max seed1 + seed2 + 33x0
			d: seed1/x / to-decimal max-value/x
			b: to-char floor (d * 31)

			forall new [new/1: new/1 xor b]
			head new
		]
		
		;--- New 4.1.0+ authentication scheme ---
		crypt-v11: func [data [binary!] seed [binary!] /local key1 key2][
			key1: checksum data 'sha1
			key2: checksum key1 'sha1
			key1 xor checksum rejoin [(to-binary seed) key2] 'sha1
		]
		
		scramble: func [data [string! none!] port [port!] /v10 /local seed][
			if any [none? data empty? data][return make binary! 0]
			seed: port/extra/crypt-seed
			if v10 [return crypt-v10 data copy*/part seed 8]
			either port/extra/protocol > 9 [
				either port/extra/auth-v11 [
					crypt-v11 to-binary data seed
				][
					crypt-v10 data seed
				]
			][
				crypt-v9 data seed
			]
		]
	]

	scramble: get in scrambler 'scramble
	
;------ Data reading ------

	b0: b1: b2: b3: int: int24: low: long: long64: string: field: len: byte: s: none
	byte-char: complement charset []
	null: to-char 0
	ws: charset " ^-^M^/"

	read-bin-string: [[copy string to null null] | [copy string to end]] ;null-terminated string
	read-string: [read-bin-string (string: to string! string)] ;null-terminated string
	read-byte: [copy byte byte-char (byte: to integer! :byte)]

	;mysql uses little endian for all integers
	read-int: [
		read-byte (b0: byte)
		read-byte (b1: byte	int: b0 + (256 * b1))
	]
	read-int24: [
		read-byte (b0: byte)
		read-byte (b1: byte)
		read-byte (b2: byte	int24: b0 + (256 * b1) + (65536 * b2))
	]
	read-long: [
		read-byte (b0: byte)
		read-byte (b1: byte)
		read-byte (b2: byte)
		read-byte (
			b3: byte
			long: to-integer b0 or (shift b1 8) or (shift b2 16) or (shift b3 24) ;use or instead of arithmetic operations since rebol doesn't handle unsigned integers and the number could be larger than (2^31 - 1)
		)
	]
	read-long64: [
		read-long (low: long)
		read-long (long64: (shift/logical long 32) or low)
	]
	read-length: [; length coded binary
		#"^(FC)" read-int (len: int)
		| #"^(FD)" read-int24 (len: int24)
		| #"^(FE)" read-long64 (len: long64)
		| read-byte (len: byte)
	]
	read-field: [ ;length coded string
		"^(FB)" (field: none)
		| read-length (if any [negative? len len > 2147483647] [len: 2147483647]) ;no field is that long, so it ends the row
			copy field [len byte-char]
	]
	
	read-cmd: func [port [port!] cmd [integer!] /local res][
		either cmd = defs/cmd/statistics [
			to-string read-packet port
		][
			res: read-packet port
			either all [cmd = defs/cmd/ping zero? port/extra/last-status][true][none]
		]
	]
	
;------ Data sending ------

	write-byte: func [value [integer!] /local b][
		b: skip to binary! value 7
	]
	
	write-int: func [value [integer!]][
		join write-byte value % 256 write-byte value / 256
	]

	write-int24: func [value [integer!]][
		join write-byte value % 256 [
			write-byte (value // 256) and 255
			write-byte (value // 65536) and 255
		]
	]

	write-long: func [value [integer!]][
		join write-byte value % 256 [
			write-byte (value // 256) and 255
			write-byte (value // 65536) and 255
			write-byte (value // 16777216) and 255
		]
	]

	write-string: func [value [string! none! binary!] /local t][
		if none? value [return make binary! 0]
		;log-debug 'MySQL["writing a string:" mold value]
		to-binary join value to char! 0
	]
	
	pack-packet: func [port [port!] data /local header][
		while [16777215 <= length? data] [; size < 2**24 - 1
			header: join
				#{FFFFFF}
				write-byte port/extra/seq-num: port/extra/seq-num + 1

			insert data header
			data: skip data 16777215 + length? header
		]
		;;log-debug 'MySQL["write function port state " open? tcp-port]
		;if not open? tcp-port [open tcp-port]
		;log-debug 'MySQL["state:" tcp-port/extra/state]
		header: join
			write-int24 length? data
			write-byte port/extra/seq-num: port/extra/seq-num + 1

		insert data header
		head data
	]

	send-packet: func [port [port!] data [binary!] /local tcp-port header][
		write port pack-packet port data
	]

	send-cmd: func [port [port!] cmd [integer!] cmd-data] compose/deep [
		port/extra/seq-num: -1
		port/extra/received: 0
		port/extra/current-cmd: cmd
		;log-debug 'MySQL["sending cmd:" cmd]
		send-packet port rejoin [
			write-byte cmd
			port/extra/current-cmd-data: 
			switch/default cmd [
				(defs/cmd/quit)			[""]
				(defs/cmd/shutdown)		[""]
				(defs/cmd/statistics)	[""]
				(defs/cmd/debug)		[""]
				(defs/cmd/ping)			[""]
				(defs/cmd/field-list)	[write-string pick cmd-data 1]
				(defs/cmd/reload)		[write-byte encode-refresh cmd-data]
				(defs/cmd/process-kill)	[write-long pick cmd-data 1]
				(defs/cmd/change-user)	[
					rejoin [
						write-string pick cmd-data 1
						write-string scramble pick cmd-data 2 port
						write-string pick cmd-data 3
					]
				]
			][either string? cmd-data [cmd-data][pick cmd-data 1]]
		]
		;log-debug 'MySQL["sent a command"]
		port/extra/state: 'sending-cmd
	]
	
	insert-query: func [port [port!] data [string! block!]][
		log-debug 'MySQL["insert-query:" data]
		send-cmd port defs/cmd/query data
		none
	]
	
	insert-cmd: func [port [port!] data [block!] /local type][
		;log-debug 'MySQL["inserting cmd:" mold data]
		type: select defs/cmd data/1
		either type [
			send-cmd port type next data
		][
			cause-error 'user 'message reform ["Unknown command" data/1]
		]
	]

	refuse-server: func [
		"Closes the connection and raises an error about what the server sent"
		port [port!]
		reason [string! block!]
		/local mysql-port
	][
		reason: ajoin compose [(reason)] ;before the port it may read is closed
		mysql-port: port/extra/mysql-port
		close port
		mysql-port/extra: none
		do make error! [type: 'Access id: 'Protocol arg1: reason]
	]

	note-status: func [
		"Keeps the server's status, which says how it reads a string"
		pl [object!]
		status [integer!]
	][
		pl/server-status: status
		pl/more-results?: not zero? status and 8
	]

	on-error-packet: func[
		port [port!]
		buf [binary!]
		/local pl
	][
		pl: port/extra
		remove/part pl/mysql-port/extra/pending-requests pl/mysql-port/extra/pending-block-size
		read-error-packet pl buf
		cause-error 'mysql 'message reduce [pl/error-code pl/error-msg]
	]

	on-refused-sign-in: func[
		"The server ends a connection that it refuses, so it cannot be used again"
		port [port!]
		buf [binary!]
		/local pl
	][
		pl: port/extra
		read-error-packet pl buf
		close port
		pl/mysql-port/extra: none
		cause-error 'mysql 'message reduce [pl/error-code pl/error-msg]
	]

	read-error-packet: func[
		pl [object!]
		buf [binary!]
	][
		parse next buf case [
			pl/capabilities and defs/client/protocol-41 [
				[
					read-int 	(pl/error-code: int)
					6 skip
					read-string (pl/error-msg: string)
				]
			]
			any [none? pl/protocol pl/protocol > 9][
				[
					read-int 	(pl/error-code: int)
					read-string (pl/error-msg: string)
				]
			]
			true [
				pl/error-code: 0
				[read-string (pl/error-msg: string)]
			]
		]
	]

	parse-a-packet: func [
		port [port!]
		buf [binary!]
		/local pl status rules
	][
		pl: port/extra

		log-trace 'MySQL["parsing a packet:" mold buf]
		pl/last-status: status: to integer! buf/1
		pl/error-code: pl/error-msg: none

		switch status [
			255 [
				pl/state: 'idle
				on-error-packet port buf
				return 'ERR
			]
			254 [
				if 9 > length? buf [
					if 5 = length? buf [
						parse/case next buf [
							read-int	(pl/current-result/warnings: int)
							read-int	(note-status pl int)
						]
					]
					return 'EOF
				]
			]
			0 [
				if none? pl/expecting [
					rules: copy [
						read-length	(pl/current-result/affected-rows: len)
						read-length (pl/current-result/last-insert-id: len)
						read-int	(note-status pl int pl/current-result/server-status: int)
					]
					if pl/capabilities and defs/client/protocol-41 [
						append rules [
							read-int (pl/current-result/warnings: int)
						]
					]
					; ignore session track info
					parse/case next buf rules
				]
				return 'OK
			]
			251 [; #fb
				return 'FB
			]
		]
		return 'OTHER
	]

	start-next-cmd: func [
		port [port!]
		/local pl qry
	][
		pl: port/extra
		either empty? pl/o-buf [
			pl/state: 'idle
		][
			qry: take pl/o-buf
			do-tcp-insert port qry/1 qry/2
		]
	]

	emit-event: func [
		port
		evt-type
		/local mysql-port pl
	][
		pl: port/extra
		mysql-port: pl/mysql-port
		log-debug 'MySQL ["Event:^[[22m" evt-type]
		case compose [
			(evt-type = 'read) [
				log-debug 'MySQL["emitting result (" length? pl/results ")"]
				mysql-port/data: convert-results port pl/results pl/result-options
				append system/ports/system make event! [type: evt-type port: mysql-port]
			]
			(any [
					evt-type = 'wrote
					evt-type = 'connect
					evt-type = 'close
				])[
				append system/ports/system make event! [type: evt-type port: mysql-port]
			]
		][
			cause-error 'user 'message rejoin ["Unsupported event: " type]
		]
	]

	process-a-packet: func [
		port [port!]
		buf [binary!] "the packet buffer"
		/local
		pl
		col
		row
		mysql-port
		pkt-type
		blob-to-text
		text-type
		columns-expected
	][
		pl: port/extra
		mysql-port: pl/mysql-port
		log-debug 'MySQL["processing a packet in state:" pl/state]
		log-trace 'MySQL["buf:" mold buf]
		switch pl/state [
			reading-greeting [
				process-greeting-packet port buf
				either 'mysqls = mysql-port/scheme/name [
					send-packet port pack-ssl-request port
					pl/state: 'sending-ssl-request
				][
					send-packet port pack-auth-packet port
					pl/state: 'sending-auth-pack
				]
				log-debug 'MySQL["state changed to" pl/state]
				pl/stream-end?: true ;wait for a WROTE event
			]

			reading-auth-resp [
				switch/default to integer! buf/1 [
					0 [
						log-debug 'MySQL "handshaked"
						emit-event port 'connect
						;log-debug 'MySQL["o-buf after auth resp:" mold port/extra/o-buf]
						start-next-cmd port
					]
					255 [on-refused-sign-in port buf]
					254 [
						string: none
						parse next buf [copy string to #"^@" to end]
						refuse-server port [
							"The server asks for a sign-in this client does not have: "
							either string [mold to string! string]["the one from before MySQL 4.1"]
						]
					]
				][
					refuse-server port "The server did not answer the sign-in"
				]
				pl/stream-end?: true ;done or wait for a WROTE event
			]

			reading-cmd-resp [;reading a response
				;check if we've got enough data
				log-debug 'MySQL["read a cmd response for" pl/current-cmd]
				switch/default parse-a-packet port buf [
					OTHER [
						case [
							pl/current-cmd = defs/cmd/field-list [
								;the columns themselves come at once, with no count before them
								pl/state: 'reading-fields
								process-a-packet port buf
							]
							pl/current-cmd = defs/cmd/query [
								unless all [
									parse/case buf [read-length to end]
									len > 0
									len <= most-columns
								][
									refuse-server port "The server sent no sound number of columns"
								]
								pl/current-result/n-columns: len
								log-debug 'MySQL["Read number of columns:" len]
								pl/state: 'reading-fields
							]
							'else [
								cause-error 'user 'message reduce ["Unexpected response" pl]
							]
						]
					]
					OK [;other cmd response
						pl/stream-end?: not pl/more-results?
						pl/current-result/query-finish-time: now/precise
						append pl/results pl/current-result
						either pl/stream-end? [
							emit-event port 'read
							log-debug 'MySQL["Stream ended by an OK packet"]
							start-next-cmd port
							exit
						][
							pl/current-result: make result-class [
								query-start-time: pl/current-result/query-start-time
							]
						]
					]
					FB [;LOCAL INFILE request
						refuse-server port "The server asked for a file of this machine, which this client never sends"
					]
				][
					cause-error 'user 'message reduce ["Unexpected number of fields" pl]
				]
				log-debug 'MySQL["stream-end? after reading-cmd-resp:" pl/stream-end?]
			]

			reading-fields [
				pkt-type: 'OTHER
				if 0 != to integer! first buf [; string with a length of 0, will be confused as an OK packet
					pkt-type: parse-a-packet port buf
				]
				switch/default pkt-type [
					OTHER [
						columns-expected: either pl/current-cmd = defs/cmd/query [pl/current-result/n-columns][most-columns]
						if columns-expected <= length? pl/current-result/columns [
							refuse-server port "The server sent more columns than it said"
						]
						col: make column-class []
						unless either pl/capabilities and defs/client/protocol-41 [
							parse/case buf [
								read-field 	(col/catalog: to string! field)
								read-field 	(col/db: to string! field)
								read-field	(col/table: to string!	field)
								read-field	(col/org_table: to string!	field)
								read-field	(col/name: to string! field)
								read-field	(col/org_name: to string! field)
								read-byte	;filler
								read-int	(col/charsetnr: int)
								read-long	(col/length: long)
								read-byte	(col/type: decode/type byte)
								read-int	(col/flags: decode/flags int)
								read-byte	(col/decimals: byte)
								read-int	;filler, always 0
								opt [read-length (col/default: len)]
								to end
							]
						][
							parse/case buf [
								read-field	(col/table:	to string! field)
								read-field	(col/name: 	to string! field)
								read-length	(col/length: len)
								read-length	(col/type: decode/type len)
								read-length	(col/flags: decode/flags len)
								read-byte	(col/decimals: byte)
								to end
							]
						][
							refuse-server port "The server sent a column that does not hold its own fields"
						]
						blob-to-text: [blob text tinyblob tinytext mediumblob mediumtext longblob longtext]
						unless none? text-type: select blob-to-text col/type [
							unless find col/flags 'binary [
								col/type: text-type
							]
						]
						if none? pl/current-result/columns [
							pl/current-result/columns: make block! pl/current-result/n-columns
						]
						;log-debug 'MySQL["read a column: " col/name]
						append pl/current-result/columns :col
						pl/state: 'reading-fields
					]
					EOF [
						if all [
							pl/current-cmd = defs/cmd/query
							pl/current-result/n-columns <> length? pl/current-result/columns
						][
							refuse-server port "The server sent fewer columns than it said"
						]
						case compose [
							(pl/current-cmd = defs/cmd/query) [
								pl/state: 'reading-rows
							]
							(pl/current-cmd = defs/cmd/field-list) [
								log-debug 'MySQL["result ended for field-list"]
								pl/current-result/query-finish-time: now/precise
								append pl/results pl/current-result
								pl/stream-end?: not pl/more-results?
								either pl/stream-end? [
									emit-event port 'read
									start-next-cmd port
									exit
								][
									;prepare for next result set
									pl/current-result: make result-class [
										query-start-time: pl/current-result/query-start-time
									]
								]
							]
							'else [
								cause-error 'user 'message reduce ["unexpected EOF" pl]
							]
						]
					]
				][
					cause-error 'user 'message reduce ["Unexpected fields" pl]
				]
			]

			reading-rows [
				pkt-type: 'OTHER
				if 0 != to integer! first buf [; string with a length of 0, will be confused as an OK packet
					pkt-type: parse-a-packet port buf
				]
				switch/default pkt-type [
					OTHER FB[
						row: make block! pl/current-result/n-columns
						;log-debug 'MySQL["row buf:" copy/part buf pl/next-packet-length]
						unless parse/case buf [pl/current-result/n-columns [read-field (append row field)]][
							refuse-server port "The server sent a row that does not hold its own fields"
						]
						;log-debug 'MySQL["row:" mold row]
						if none? pl/current-result/rows [
							pl/current-result/rows: make block! 10
						]
						either pl/result-options/flat? [
							insert* tail pl/current-result/rows row
						][
							insert*/only tail pl/current-result/rows row
						]
						pl/state: 'reading-rows
					]
					; TODO: an OK packet can be sent here if CLIENT_DEPRECATE_EOF was set for MySQL > 5.7
					EOF [
						if pl/result-options/auto-conv? [convert-types port pl/current-result/rows]
						if pl/result-options/newlines? [
							either pl/result-options/flat? [
								new-line/skip pl/current-result/rows true pl/current-result/n-columns
							][
								new-line/all pl/current-result/rows true
							]
						]
						pl/current-result/query-finish-time: now/precise
						log-debug 'MySQL["Length of rows in current result:" length? pl/current-result/rows]
						append pl/results pl/current-result
						;log-debug 'MySQL["results length: " length? pl/results]
						either pl/more-results? [
							pl/stream-end?: false
							pl/state: 'reading-cmd-resp
							pl/current-result: make result-class [query-start-time: pl/query-start-time] ;get ready for next result set
						][
							pl/stream-end?: true
							log-debug 'MySQL["Emitting read event because of no more results"]
							emit-event port 'read
							;log-debug 'MySQL["o-buf after reading query resp:" mold port/extra/o-buf]
							start-next-cmd port
							exit
						]
					]
				][
					;log-debug 'MySQL["unexpected row" mold pl]
					cause-error 'user 'message reduce ["Unexpected row" pl]
				]
				;log-debug 'MySQL["stream-end? after reading-rows:" pl/stream-end?]
			]

			idle [
				log-debug 'MySQL["unprocessed message from server" tcp-port/data]
				break
			]
		][
			cause-error 'user 'message rejoin [rejoin ["never be here in read" pl/state]]
		]
	]

	process-greeting-packet: func [
		port [port!]
		data [binary!]
		/local pl whole?
	][
		log-debug 'MySQL["processing a greeting packet"]
		pl: port/extra
		if data/1 = 255 [on-refused-sign-in port data]
		whole?: parse data [
			read-byte 	(pl/protocol: byte)
			read-string (pl/version: string)
			read-long 	(pl/thread-id: long)
			read-bin-string	(pl/crypt-seed: string)
			read-int	(pl/capabilities: int)
			read-byte	(pl/character-set: byte)
			read-int	(pl/server-status: int) 
			read-int	(pl/capabilities: (shift int 16) or pl/capabilities)
			read-byte	(pl/seed-length: byte)
			10 skip		; reserved for future use
			read-bin-string	(
				if string [
					pl/crypt-seed: join copy* pl/crypt-seed string
					pl/auth-v11: yes
				]
			)
			to end		; skipping data for pre4.1.x protocols
		]

		unless all [
			whole?
			pl/protocol = 10
			seed-size = length? pl/crypt-seed
			not zero? pl/capabilities and defs/client/protocol-41
			not zero? pl/capabilities and defs/client/secure-connection
		][
			refuse-server port "This is no MySQL server, or one from before MySQL 4.1, whose sign-in is easily broken"
		]
		if all [
			'mysqls = pl/mysql-port/scheme/name
			zero? pl/capabilities and defs/client/ssl
		][
			refuse-server port "The server offers no encryption, so nothing was sent"
		]
		;show-server pl
	]

	client-capabilities: func [
		port [port!]
		/local spec flags
	][
		spec: port/extra/mysql-port/spec
		flags: defs/client/found-rows
			or defs/client/connect-with-db
			or defs/client/long-password
			or defs/client/transactions
			or defs/client/protocol-41
			or defs/client/secure-connection
			or defs/client/multi-results
		if true = spec/multi-queries [flags: flags or defs/client/multi-queries]
		if 'mysqls = port/extra/mysql-port/scheme/name [flags: flags or defs/client/ssl]
		flags
	]

	pack-ssl-request: func [
		"The start of the sign-in, which a server answers with its half of the TLS handshake"
		port [port!]
	][
		rejoin [
			write-long client-capabilities port
			write-long to integer! #1000000 ;max packet length, the value 16M is from mysql.exe
			write-byte utf8mb4
			{^@^@^@^@^@^@^@^@^@^@^@^@^@^@^@^@^@^@^@^@^@^@^@} ;23 0's
		]
	]

	pack-auth-packet: func [
		port [port!]
		/local spec key
	][
		spec: port/extra/mysql-port/spec
		rejoin [
			pack-ssl-request port
			write-string any [spec/user ""]
			write-byte length? key: scramble spec/pass port
			key
			write-string database-of spec
		]
	]

	database-of: func [
		"The name of the database: everything after the host in an address"
		spec [object!]
		/local name
	][
		name: ajoin [any [spec/path ""] any [spec/target ""]]
		if #"/" = first name [remove name]
		name
	]

	check-spec: func [
		"A name goes into the sign-in up to a zero byte, so it cannot hold one"
		spec [object!]
	][
		foreach name reduce [any [spec/user ""] database-of spec] [
			if find name #"^@" [
				do make error! [type: 'Access id: 'Protocol arg1: "A name to sign in with holds a zero byte"]
			]
		]
	]

	encrypt: closure [ ;a closure, because the awake handler below uses its words after it has returned
		"Puts TLS between the driver and its connection, which has said that it will"
		tcp-port [port!]
		/local pl wire
	][
		pl: tcp-port/extra
		wire: make port! [scheme: 'mysql-wire]
		wire/extra: pl
		wire/awake: :tcp-awake
		wire/state: open [scheme: 'tls conn: tcp-port]
		wire/state/awake: func [event] [
			if event/type = 'error [
				refuse-server wire ["The connection could not be encrypted: " event/port/extra/error/arg1]
			]
			wire/data: event/port/data
			tcp-awake make event! [type: event/type port: wire]
		]
		pl/mysql-port/extra/tcp-port: wire
	]
	
;------ Public interface ------
	clear-data: func [ port ][
		clear port/data
		;port/extra/tcp-port/spec/response: make binary! 0
	]

	tcp-awake: func [event
		/local 
		tcp-port
		mysql-port
		pl
		packet-len
		packet
	][
		tcp-port: event/port
		mysql-port: tcp-port/extra/mysql-port
		pl: tcp-port/extra
		pl/last-activity: now/precise

		log-debug 'MySQL["tcp event:" event/type]
		;log-debug 'MySQL["o-buf:" mold tcp-port/extra/o-buf]
		;;log-debug 'MySQL["locals:" mold tcp-port/extra]
		;pl/exit-wait?: false
		switch event/type [
			error [
				cause-error 'Access 'read-error reduce [event/port "unknown" event]
				return true
			]
			lookup [
				;;log-debug 'MySQL"loop up"
				open tcp-port
			]
			connect [
				;;log-debug 'MySQL"connect"
				if 'mysql-wire = tcp-port/scheme/name [ ;the connection is encrypted now
					send-packet tcp-port pack-auth-packet tcp-port
					pl/state: 'sending-auth-pack
					return false
				]
				read tcp-port ;greeting from server
				pl/packet-state: 'reading-packet-head
				pl/next-packet-length: std-header-length
				pl/state: 'reading-greeting
				pl/stream-end?: false
			]
			read [
				;;log-debug 'MySQL"read event"
				log-trace 'MySQL["buffer:" mold tcp-port/data]
				log-debug 'MySQL["current buffer length:" length? tcp-port/data]
				;log-debug 'MySQL["buffer with data:" mold tcp-port/data]
				while [true] [
					log-debug 'MySQL["next-len:" pl/next-packet-length ", buf: " length? tcp-port/data]
					either pl/next-packet-length > length? tcp-port/data [; not enough data
						read tcp-port
						;log-debug 'MySQL["keep reading"]
						break
					][
						;log-debug 'MySQL["current state:" pl/state]
						switch/default pl/packet-state [
							reading-packet-head [
								;log-debug 'MySQL["read a packet head" mold copy/part tcp-port/data std-header-length]
								parse tcp-port/data [
									read-int24  (pl/packet-len: int24)
									read-byte	(pl/seq-num: byte)
								]
								pl/received: pl/received + pl/packet-len
								if pl/received > any [pl/mysql-port/spec/max-content pl/received] [
									refuse-server tcp-port ["The answer is longer than max-content, " pl/mysql-port/spec/max-content " bytes"]
								]
								if zero? pl/packet-len + length? pl/buf [
									refuse-server tcp-port "The server sent an empty packet"
								]
								pl/packet-state: 'reading-packet
								pl/next-packet-length: pl/packet-len
								;log-debug 'MySQL["expected length of next packet:" pl/next-packet-length]
								remove/part tcp-port/data std-header-length
							]
							reading-packet [
								;log-debug 'MySQL["read a packet"]
								either pl/packet-len < 16777215 [; a complete packet is read
									log-debug 'MySQL["a COMPLETE packet is received"]
									packet: append/part pl/buf tcp-port/data pl/packet-len
									pl/buf: make binary! 4
									pl/packet-state: 'reading-packet-head
									pl/next-packet-length: std-header-length
									remove/part tcp-port/data pl/packet-len
									process-a-packet tcp-port packet ;adjust `state' for next step
								][  ; part of a big packet
									log-debug 'MySQL["a CHUNK of a packet is received"]
									append/part pl/buf tcp-port/data pl/packet-len
									pl/packet-state: 'reading-packet-head
									pl/next-packet-length: std-header-length
									remove/part tcp-port/data pl/packet-len
								]
								if pl/stream-end? [
									log-debug 'MySQL["stream ended, exiting"]
									break
								]
							]
						][
							cause-error 'user 'message reduce [rejoin ["should never be here: read " pl/state]]
						]
					]
				]
			]
			wrote[
				switch/default pl/state [
					sending-cmd [
						pl/state: 'reading-cmd-resp
						emit-event tcp-port 'wrote
						;get ready for result
						pl/current-result: make result-class [query-start-time: pl/query-start-time]
						pl/results: make block! 1
						pl/more-results?: false
						pl/stream-end?: false
						unless all [
							empty? pl/results
							empty? pl/current-result/rows
						][
							cause-error 'user 'message ["rows is not properly initialized"]
						]
						;log-debug 'MySQL["result is properly initialized"]
					]
					sending-auth-pack [
						pl/state: 'reading-auth-resp
					]
					sending-ssl-request [
						encrypt tcp-port
						return false
					]
				][
					cause-error 'user 'message reduce [rejoin ["never be here in wrote " pl/state]]
				]

				read tcp-port
				pl/packet-state: 'reading-packet-head
				pl/next-packet-length: std-header-length
				;;log-debug 'MySQL"write event"
				;send more request
				;return true
			]
			close [
				;close mysql-port
				log-debug 'MySQL["TCP port closed"]
				close tcp-port
				emit-event tcp-port 'close
				return true
			]
		]
		false
	];-----------end awake --------------

	tcp-insert: func [
		"write/cache the data"
		port [port!]
		data [string! block!]
		options [object!]
	][
		;;log-debug 'MySQL["inserting to " mold port]
		;log-debug 'MySQL["state:" port/extra/state]
		either 'idle = port/extra/state [
			do-tcp-insert port data options
		][
			append/only port/extra/o-buf reduce [data options]
		]
		;log-debug 'MySQL[port/spec/scheme "o-buf:" mold port/extra/o-buf]
	]

	do-tcp-insert: func [
		"actually write the data to the tcp port"
		port [port!]
		data [string! block!]
		options [object!]
		/local pl res
	][
		pl: port/extra
		;log-debug 'MySQL["do-tcp-insert" mold data]
		
		pl/result-options: options
		pl/query-start-time: now/precise
		if port/data [clear port/data] ;an answer to a command cannot come before the command
		quotes-by-doubling?: not zero? pl/server-status and no-backslash-escapes
		res: either block? data [
			if empty? data [cause-error 'user 'message ["No data!"]]
			either string? data/1 [
				insert-query port mysql-map-rebol-values data
			][
				insert-cmd port data
			]
		][
			insert-query port data
		]
		res
	]; end insert function


	open-tcp-port: func [
		port [port!] "mysql port"
		/local conn spec
	][
		spec: port/spec
		conn: make port![
			scheme: 'tcp
			host:    spec/host
			port:    spec/port
			ref:     rejoin [tcp:// host ":" port]
			timeout: spec/timeout
		]

		conn/extra: make locals-class [
			state: 'init
			mysql-port: port
			o-buf: make block! 10
			;o-buf: copy [none]
			conv-list: copy conv-model
			current-result: make result-class []
			result-options: make result-option-class []
		]
		conn/awake: :tcp-awake
		open conn
		conn
	]

	convert-results: func [
		"convert the results to old format for compatibility"
		port [port!] "tcp port"
		results [block!]
		opts [object!]
		/local ret tmp name-fields r
	][
		;log-debug 'MySQL["converting results:" mold results]
		either any [
			port/extra/current-cmd != defs/cmd/query
		][;results from multiple queries
			return results
		][
			r: make block! length? results
			foreach ret results [
				unless opts/verbose? [
					either opts/named? [
						name-fields: func [
							rows [block!]
							columns [block!]
							/local tmp n
						][
							tmp: make block! 2 * length? rows
							repeat n length? columns [
								append tmp columns/:n/name
								append tmp rows/:n
							]
							tmp
						]
						either opts/flat? [
							if ret/n-columns < length? ret/rows [
								cause-error 'user 'message ["/flat and /name-fields can't be used for this case, because of multiple rows"]
							]
							ret: name-fields ret/rows ret/columns
						][
							rows: ret/rows
							forall rows [
								change/only rows name-fields first rows ret/columns
							]
							ret: rows
						]
					][
						ret: ret/rows
					]
				]
				append/only r ret
			]
			return either 1 = length? r [r/1][r]
		]
	]

	
	put system/catalog/errors 'MySQL make object! [
		code: 1000
		type: "MySQL-errors"
		message: ["[" :arg1 "]" :arg2] ;arg1: [error code] ;arg2: error message
	]
]

sys/make-scheme [
	name: 'mysql
	title: "MySQL Driver"
	
	spec: make system/standard/port-spec-net [
		path: %""
		port: 3306
		timeout: 120
		user:
		pass: none
		max-content: 268435456 ;= the longest answer to one command, in bytes; none is no limit
		multi-queries: none    ;= true to allow several statements in one query
	]
	
	info: make system/standard/file-info [
	]
		
	
	awake: func [
		event [event!]
		/local pl cb mode spec
	][
		log-debug 'MySQL["mysql port event:" event/type]
		pl: event/port/extra
		pl/last-activity: now/precise
		switch/default event/type [
			connect [
				; remove stored password and rebuild the reference
				; so password is not visible in logs
				spec: event/port/spec
				spec/pass: none
				spec/ref: as url! ajoin [
					event/port/scheme/name "://" spec/user #"@" spec/host #":" spec/port spec/path spec/target
				]
				log-info 'MySQL ["Connected:^[[22m" spec/ref]
				pl/handshaked?: true
				if pl/exit-wait-after-handshaked? [return true]
			]
			read [
				log-debug 'MySQL["pending requests:" mold pl/pending-requests "block size:" pl/pending-block-size]
				mode: first pl/pending-requests
				switch/default mode [
					async [
						cb: second pl/pending-requests
						case [
							function? :cb [
								;log-debug 'MySQL["a function callback:" mold :cb]
								cb event/port/data
							]
							any [word? cb path? cb][
								log-debug 'MySQL["a word/path callback:" mold cb]
								set cb event/port/data
							]
							block? cb [
								;log-debug 'MySQL["a block callback:" mold cb]
								do cb
							]
							none? cb [
								log-debug 'MySQL["a none callback, ignored"]
								;ignored
							]
							'else [
								cause-error 'user 'message reduce [rejoin ["unsupported callback:" mold cb]]
							]
						]
						remove/part pl/pending-requests pl/pending-block-size
					]
					sync [
						log-debug 'MySQL["got response (" length? event/port/data ")"]
						;log-debug 'MySQL["sync mode should exit"]
						remove/part pl/pending-requests pl/pending-block-size
						return true
					]
				][
					cause-error 'user 'message reduce [rejoin ["unsupported query mode: " mold mode]]
				]
			]
			wrote [
				;log-debug 'MySQL["mysql port query sent"]
			]
			close [
				log-debug 'MySQL["port closed"]
				event/port/extra: none
				cause-error 'Access 'not-connected reduce [event/port none none]
			]
		][
			cause-error 'user 'message reduce [rejoin ["unsupported event type on mysql port:" event/type]]
		]
		false
	]

	actor: [
		; ------------- new open ---------
		open: func [
			port[port! url!]
		][	
			;;log-debug 'MySQL" new open function "
			if port/extra [return port] ;it is connected, or about to be
			if none? port/spec/host [cause-error 'Access 'invalid-spec port/spec]
			mysql-driver/check-spec port/spec
			port/extra: make object! [
				handshaked?: false
				exit-wait-after-handshaked?: false
				pending-requests: copy []
				pending-block-size: 2
				last-activity: now/precise
				async?: false
				tcp-port: mysql-driver/open-tcp-port port
			]
			
			port/awake: :awake
			return port
		]
		
		open?: func [port [port!]][
			all [port/extra open? port/extra/tcp-port port/extra/handshaked?]
		]

		close: func [
			port [port!]
			/local tcp-port
		][
			unless port/extra [return port]
			tcp-port: port/extra/tcp-port
			tcp-port/spec/timeout: 4
			if open? tcp-port [
				try [;allow this to fail, so the port will always be closed
					mysql-driver/send-cmd tcp-port mysql-driver/defs/cmd/quit []
				]
			]
			close tcp-port
			log-info 'MySQL ["Closed:^[[22m" port/spec/ref]
			tcp-port/awake: none
			port/state: none
			port/extra: none
			port
		]

		insert: func [
			port [port!]
			data [block!] "hackish: if the first element in the block is an object, then it's an option object"
			/local tcp-port options pl query
		][
			unless port/extra [cause-error 'Access 'not-connected reduce [port none none]]
			pl: port/extra
			tcp-port: pl/tcp-port
			options: data/1
			either object? options [
				either all [logic? :options/async? not :options/async?][
					append pl/pending-requests reduce ['sync none]
				][
					if options/named? [
						cause-error 'user 'message ["/named can't be used with /async"]
					]
					append pl/pending-requests reduce ['async :options/async?]
				]
				query: data/2
			][
				append pl/pending-requests reduce ['sync none]
				query: data
			]
			log-trace 'MySQL["inserting a query:" mold data mold pl/pending-requests]
			mysql-driver/tcp-insert tcp-port query options
			;log-trace 'MySQL["tcp-port locals after insert" mold tcp-port/extra]
		]
		
		copy: func [
			port[port!]
			/part data [integer!]
		][
			either part [
				copy/part port/data data
			][
				copy port/data
			]
		]
	]; end actor
		
]; end sys/make-scheme

sys/make-scheme/with [
	name:  'mysqls
	title: "MySQL Driver, encrypted"
] 'mysql

sys/make-scheme [
	name:  'mysql-wire
	title: "What the MySQL driver reads and writes once its connection is encrypted"
	spec:  make system/standard/port-spec-net [timeout: none]
	actor: [
		open?: func [port [port!]][all [port/state open? port/state]]
		read:  func [port [port!]][read port/state port]
		write: func [port [port!] value [binary!]][write port/state value port]
		close: func [port [port!]][
			if port/state [close port/state]
			port/state: none
			port
		]
	]
]

wait-for-server: func [
	"Waits on this connection alone, or beside the ports that encrypt it"
	port [port!]
][
	either 'mysqls = port/scheme/name [
		wait [port port/spec/timeout]
	][
		wait/only [port port/extra/tcp-port port/spec/timeout]
	]
]

send-sql: func [

	port [port!]
	data [string! block!]
	/flat "return a flatten block"
	/raw "do not do type conversion"
	/named
	/async cb [word! path! function! block! none!] "call send-sql asynchronously: set result to word, call function with the result or evaluate the block"
	/verbose "return detailed info"
	/local result pl old-handshaked? ret-from-wait
][
	pl: port/extra

	unless any [async open? port] [
		cause-error 'Access 'not-connected reduce [port none none]
	]

	data: reduce [
		make mysql-driver/result-option-class [
			flat?:      flat
			auto-conv?: not raw
			named?:     named
			verbose?:   verbose
			async?: either async [:cb][off]
		]
		data
	]

	insert port data
	;log-debug 'MySQL["send-sql: " mold data]
	;log-debug 'MySQL["in send-sql, current pending requests:" mold pl/pending-requests]
	unless async [
		;log-debug 'MySQL["handshaked?:" pl/handshaked?]
		old-handshaked?: pl/handshaked?
		while [pl/last-activity + port/spec/timeout >= now/precise][
			;will not return unless: 1) handshaked, 2) sync request processed, or 3) error
			ret-from-wait: wait-for-server port
			either port = ret-from-wait [
				;assert [empty? pl/pending-requests]
				;log-debug 'MySQL["port/data:" mold port/data]
				return port/data
			][
				if port? ret-from-wait [
					assert [ret-from-wait = port/extra/tcp-port]
					print ["******* Unexpected wakeup from tcp-port *********"]
				]
				;log-debug 'MySQL"wait returned none"
				throw-timeout port
			]
			;log-debug 'MySQL["trying again..."]
		]
		throw-timeout port
	]
]

throw-timeout: func[port [port!]] [
	cause-error 'Access 'timeout to url! rejoin [port/spec/scheme "://" port/spec/host #":" port/spec/port]
]

connect-sql: func [
	"Opens connection to MySQL port (waits for a handshake)"
	port [port! url!] "MySQL port or url"
	/local p
][
	if any [url? port not open? port][ port: open port ]
	if port/extra/handshaked? [return port]
	port/extra/exit-wait-after-handshaked?: true
	p: wait-for-server port
	if port? p [return port]
	throw-timeout port
]

