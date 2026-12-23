Rebol [
	title:  "SMTP protocol scheme"
	name:    smtp
	type:    module
	author:  ["Graham" "Oldes"]
	rights:  BSD
	version: 1.1.0
	date:    14-Jul-2022
	file:    %prot-smtp.reb
	notes: {
		0.0.1 original tested in 2010
		0.0.2 updated for the open source versions
		0.0.3 Changed to use a synchronous mode rather than async.  Authentication not yet supported
		0.0.4 Added LOGIN, PLAIN and CRAM-MD5 authentication.  Tested against CommunigatePro
		0.0.5 Changed to move credentials to the url or port specification
		0.0.6 Fixed some bugs in transferring email greater than the buffer size.
		1.0.0 Oldes: Updated to work with my Rebol3 fork; including TLS.
		1.0.1 Oldes: Using extenal IP in the EHLO message, when domain-name is not available
		1.1.0 Oldes: Recipient's address validation and possibility to have more than one
		JEBOL: hardened against a hostile server and hostile mail; mezz/CHANGES.md lists what differs

		Note that if your password does not work for gmail then you need to 
		generate an app password.  See https://support.google.com/accounts/answer/185833
		
		synchronous mode
		write smtp://user:password@smtp.clear.net.nz [ 
			from:
			to: 
			message: 
		]
		
		eg: write smtp://user:password@smtp.yourisp.com compose [
			from: me@somewhere.com
			to: recipient@other.com
			message: (message)
		]

		message: rejoin [ {To: } recipient@other.com {
From: } "R3 User" { <} me@somewhere.com {>
Date: Mon, 21 Jan 2013 17:45:07 +1300
Subject: testing from r3
X-REBOL: REBOL3 Alpha

where's my kibble?}]
		
		write [ 
			scheme: 'smtp 
			host: "smtp.yourisp.com"
			user: "joe"
			pass: "password"
			ehlo: "local.domain.name" ; optional, without it system/options/domain-name or [127.0.0.1] is used
			clear-text: true          ; optional, without it a password is sent only encrypted or to this machine
		] compose [
			from: me@somewhere.com
			to:   recipient@other.com
			message: (message)
		]
		
		Where message is an email with all the appropriate headers.
		In Rebol2, this was constructed by the 'send function
		
		If you need to use smtp asynchronously, you supply your own awake handler
		
		p: open smtp://smtp.provider.com
		p/state/connection/awake: :my-async-handler
	}
]

system/options/log/smtp: 2

max-reply: 65536
bufsize: 16384 ;-- use a write buffer of 16KiB (maximum TLS record size!) for sending large attachments

mail-obj: make object! [ 
	from: 
	to:
	message: none
]


throw-smtp-error: func [
	smtp-port  [port!]
	error [error! string! block!]
][
	log-error 'SMTP error
	unless error? error [
		error: make error! [
			type: 'Access
			id:   'Protocol
			arg1: either block? error [ajoin error][error]
		]
	]
	either object? smtp-port/extra [
		unless smtp-port/extra/error [smtp-port/extra/error: error]
		insert system/ports/system make event! [type: 'error port: smtp-port]
	][  do error ]
	true
]

refuse: func [
	"Raises an error about what the script gave, before anything is sent"
	reason [string! block!]
][
	do make error! [
		type: 'Access
		id:   'Protocol
		arg1: either block? reason [ajoin reason][reason]
	]
]

no-command: complement charset [#"^@" - #"^_" #"^~" #"<" #">"]

check-address: func [
	"An address goes into a command as it is, so it cannot hold a line break or a bracket"
	address
][
	unless all [any-string? :address parse address [some no-command]][
		refuse ["Not an address a mail can have: " mold :address]
	]
]

local-address: [
	"localhost"
	| "::1"
	| "127." 1 3 digit #"." 1 3 digit #"." 1 3 digit
]

may-send-password?: func [
	"Is the connection encrypted, or on this machine, or did the script say it need not be?"
	smtp-port [port!]
][
	to logic! any [
		'tls = smtp-port/extra/connection/scheme/name
		true = smtp-port/spec/clear-text
		parse form smtp-port/spec/host [local-address]
	]
]

whole-reply?: func [
	"Has the last line of a reply come?"
	reply [string!]
][
	parse reply [any [3 digit #"-" thru CRLF] 3 digit opt [SP to CRLF] CRLF to end]
]

prepare-message: func [
	"The message with CRLF for each line's end and a dot before each leading dot, and the line that ends it"
	message
	/local out line add-line
][
	message: either binary? message [to string! message][form message]
	out: make binary! 64 + length? message
	add-line: [(
		if #"." = first line [append out #"."]
		append append out line CRLF
	)]
	parse message [
		any [copy line any text-char [CRLF | CR | LF] add-line]
		opt [copy line some text-char add-line]
	]
	append out ".^M^/"
]
text-char: complement charset CRLF

send-more: func [
	"Writes the next part of the message, or returns false when all of it is written"
	client   [port!]
	smtp-ctx [object!]
	/local part
][
	if tail? smtp-ctx/unsent [return false]
	part: copy/part smtp-ctx/unsent bufsize
	smtp-ctx/unsent: skip smtp-ctx/unsent length? part
	log-debug 'SMTP ["Sending" length? part "bytes of" length? head smtp-ctx/unsent]
	write client part
	true
]

; auth-methods: copy []
alpha: system/catalog/bitsets/alpha
digit: system/catalog/bitsets/numeric

net-log: func[data /C /S /E /local msg][
	msg: clear ""
	case [
		C [append msg "Client: "]
		S [append msg "Server: "]
		E [log-error 'SMTP :data return :data]
	]
	append msg data
	log-debug 'SMTP trim/tail msg
	data
]

sync-smtp-handler: function [event][
	log-trace 'SMTP ["sync-smtp-handler event:" event/type event/port/spec/ref]
	; client is the real port ie. port/state/connection
	client:    event/port
	smtp-port: client/parent
	spec:      smtp-port/spec
	state:     smtp-port/state
	smtp-ctx:  smtp-port/extra
	log-trace 'SMTP ["State:" state]

	switch event/type [
		error [
			return throw-smtp-error smtp-port "Network error"
		]
		lookup [
			open client
			false
		]
		connect [
			smtp-port/state: 'EHLO
			either state = 'STARTTLS [
				log-debug 'SMTP "TLS connection established..."
				write smtp-ctx/connection to binary! net-log/C ajoin ["EHLO " spec/ehlo CRLF]
				smtp-port/state: 'AUTH
			][
				read client
			]
			false
		]

		read [
			response: append smtp-ctx/reply to string! client/data
			clear client/data
			if empty? response [return false]
			if max-reply < length? response [
				return throw-smtp-error smtp-port "The server's reply is too long"
			]
			unless whole-reply? response [
				either parse response [3 digit opt [[SP | #"-" | CR] to end] | 0 2 digit][
					read client
					return false
				][
					return throw-smtp-error smtp-port ["Not a reply from a mail server: " mold copy/part response 80]
				]
			]
			response: copy response
			clear smtp-ctx/reply

			code: none
			parse response [copy code: 3 digit to end (code: to integer! code)]

			if system/options/log/smtp > 1 [
				foreach line split-lines trim/tail copy response [
					log-debug 'SMTP ["Server:^[[32m" line]
				]
			]

			switch/default state [
				EHLO
				INIT [
					write client to binary! net-log/C ajoin ["EHLO " spec/ehlo CRLF]
					smtp-port/state: 'AUTH
					return false
				]
				AUTH [
					if code <> 250 [
						return throw-smtp-error smtp-port ["The server refused the greeting: " trim/tail response]
					]
					if all [
						'tls <> client/scheme/name
						parse response [thru "STARTTLS" CRLF to end]
					][
						smtp-port/state: 'STARTTLS
						write client to binary! net-log/C "STARTTLS^M^/"
						return false
					]
					if all [
						spec/user
						spec/pass
						parse response [thru "AUTH" [SP | #"="] copy auth-methods: to CRLF to end]
					][
						in-clear?: not may-send-password? smtp-port
						withheld?: false
						foreach auth split auth-methods SP [
							switch auth [
								"CRAM-MD5" [
									smtp-port/state: 'CRAM-MD5
									write client to binary! net-log/C "AUTH CRAM-MD5^M^/"
									return false
								]
								"LOGIN" [
									either in-clear? [withheld?: true][
										smtp-port/state: 'LOGIN
										write client to binary! net-log/C "AUTH LOGIN^M^/"
										return false
									]
								]
								"PLAIN" [
									either in-clear? [withheld?: true][
										smtp-port/state: 'PLAIN
										net-log/C "AUTH PLAIN ***"
										write client to binary! ajoin [
											"AUTH PLAIN "
											enbase/flat ajoin [spec/user #"^@" spec/user #"^@" spec/pass] 64
											CRLF
										]
										return false
									]
								]
							]
						]
						if withheld? [
							return throw-smtp-error smtp-port "The server offers no encryption, so the password was not sent"
						]
					]
					log-debug 'SMTP "Trying to send without authentication!"
					smtp-port/state: 'FROM
					write client to binary! net-log/C ajoin ["MAIL FROM: <" smtp-ctx/mail/from ">" CRLF]
					return false
				]

				STARTTLS [
					either code <> 220 [
						return throw-smtp-error smtp-port "The server refused STARTTLS"
					][
						log-debug 'SMTP "Upgrading client's connection to TLS port"
						;; tls-port will be a new layer between existing smtp and client (tcp) connections
						tls-port: open [scheme: 'tls conn: client]
						tls-port/parent: smtp-port
						client/parent: tls-port
						smtp-ctx/connection: client/extra/tls-port
						return false
					]
				]

				LOGIN [
					case [
						find/part response "334 VXNlcm5hbWU6" 16 [ ;enbased "Username:"
							; username being requested
							log-debug 'SMTP "Client: ***user-name***"
							write client to binary! ajoin [enbase/flat spec/user 64 CRLF]
						]
						find/part response "334 UGFzc3dvcmQ6" 16 [ ;enbased "Password:"
							; pass being requested
							log-debug 'SMTP "Client: ***user-pass***"
							write client to binary! ajoin [enbase/flat spec/pass 64 CRLF]
							smtp-port/state: 'PASSWORD
						]
						true [
							throw-smtp-error smtp-port join "Unknown response in AUTH LOGIN " response						
						]
					]
				]
				CRAM-MD5 [
					either code = 334 [
						auth-key: skip response 4
						auth-key: debase auth-key 64
						; compute challenge response
						auth-key: checksum/with auth-key 'md5 spec/pass
						log-debug 'SMTP "Client: ***auth-key***"
						write client to binary! ajoin [enbase/flat ajoin [spec/user SP lowercase enbase auth-key 16] 64 CRLF]
						smtp-port/state: 'PASSWORD
						false
					][
						throw-smtp-error smtp-port join "Unknown response in AUTH CRAM-MD5 " response						
					]
				]
				PLAIN
				PASSWORD [
					either code = 235 [
						write client to binary! net-log/C ajoin ["MAIL FROM: " mold as tag! smtp-ctx/mail/from CRLF]
						smtp-port/state: 'FROM
						false
					][
						throw-smtp-error smtp-port "Failed authentication"
					]
				]
				FROM
				RCPT [
					unless find [250 251] code [
						either state == 'FROM [
							throw-smtp-error smtp-port "FROM address rejected by server"
							return true ; awake.. no more job to do.
						][
							log-error 'SMTP ["Server rejects TO address:" as-red smtp-ctx/rcpt]
							smtp-ctx/rcpt: none
							smtp-ctx/recipients: smtp-ctx/recipients - 1
						]
					]
					either empty? smtp-ctx/mail/to [
						;; no more recipients, check if at least one was accepted...
						;log-trace 'SMTP ["Number of accepted recipients:" smtp-ctx/recipients]
						if smtp-ctx/recipients == 0 [
							throw-smtp-error smtp-port "There were no accepted recipients!"
							return true
						]
						;; if so, request the DATA start...
						write client to binary! net-log/C join "DATA" CRLF
						smtp-port/state: 'DATA
					][
						;; register another recipient...
						smtp-ctx/rcpt: take smtp-ctx/mail/to
						smtp-ctx/recipients: smtp-ctx/recipients + 1
						write client to binary! net-log/C ajoin ["RCPT TO: " mold as tag! smtp-ctx/rcpt crlf]
						smtp-port/state: 'RCPT
					]
					false
				]
				DATA [
					either code = 354 [
						smtp-ctx/unsent: prepare-message smtp-ctx/mail/message
						smtp-port/state: 'SENDING
						send-more client smtp-ctx
						false
					] [
						throw-smtp-error smtp-port "Not allowing us to send ... quitting"
					]
				]
				END [
					either code = 250 [
						log-info 'SMTP "Message successfully sent."
						smtp-port/state: 'QUIT
						write client to binary!  net-log/C join "QUIT" crlf
						true
					][
						throw-smtp-error smtp-port "Some error occurred on sending."
					]
				]
				QUIT [
					throw-smtp-error smtp-port "Should never get here"
				]
			][
				throw-smtp-error smtp-port ["Unknown state " state]
			]
		]
		wrote [
			switch/default state [
				SENDING [
					unless send-more client smtp-ctx [
						log-trace 'SMTP "Sending ends."
						smtp-port/state: 'END
						read client
					]
					false
				]
				QUIT [
					smtp-port/state: 'CLOSE
					insert system/ports/system make event! [type: 'close port: smtp-port]
					true
				]
			][
				read client
				false
			]
		]
		close [
			either find [QUIT CLOSE] state [true][
				throw-smtp-error smtp-port "The server closed the connection"
			]
		]
	]
]
	
sync-write: func [
	port [port!]
	body [block!]
	/local ctx result rcpt error mail
][
	log-trace 'SMTP ["sync-write state:" port/state]

	;; there may be multiple recipients...
	;; do validation before actually opening the connection.
	rcpt: select body 'to
	case/all [
		block? :rcpt [
			;; only emails are valid here, so remove everything else...
			rcpt: copy rcpt
			remove-each m rcpt [not email? m]
		]
		email? :rcpt [
			rcpt: to block! rcpt
		]
		any [not block? :rcpt empty? :rcpt] [
			refuse "There must be at least one recipient!"
		]
	]
	mail: construct/with body mail-obj
	check-address mail/from
	foreach address rcpt [check-address address]
	mail/to: :rcpt

	unless ctx: port/extra [
		open port
		ctx: port/extra
		port/state: 'READY
	]
	ctx/mail: mail
	ctx/recipients: 0

	ctx/connection/awake: :sync-smtp-handler

	if port/state = 'READY [ 
		; the read gets the data from the smtp server and triggers the events
		; that follow that is handled by our state engine in the sync-smtp-handler
		read port 
	]
	until [
		result: wait [ port ctx/connection port/spec/timeout ]
		unless port? result [
			throw-smtp-error port "SMTP timeout"
		]
		any [none? result none? port/state find [CLOSE ERROR] port/state ctx/error]
	]
	error: ctx/error
	close port
	port/extra: none
	if error? error [do error]
	true
]
	
sys/make-scheme [
	name: 'smtp
	title: "Simple Mail Transfer Protocol"
	spec: make system/standard/port-spec-net [
		port:    25
		timeout: 60
		ehlo: 
		user:
		pass: none
		clear-text: none ;= true to send a password to a server that offers no encryption
	]
	actor: [
		open: func [
			port [port!]
			/local conn spec
		][
			if port/extra [return port]
			if none? port/spec/host [
				throw-smtp-error port "Missing host address when opening smtp server"
			]
			spec: port/spec
			unless spec/ehlo [
				spec/ehlo: any [select system/options 'domain-name "[127.0.0.1]"]
			]
			spec/ehlo: form spec/ehlo
			unless parse spec/ehlo [some no-command] [
				refuse ["Not a name to greet a mail server with (ehlo): " mold spec/ehlo]
			]
			; set the port state to hold the tcp port
			port/extra: construct [
				connection:
				mail:
				error:
				rcpt:       ;= used to store the last requested RCPT address
				recipients: ;= number of accepted recipients (must be at least one to proceed data sending)
				unsent: none ;= what is left of the message to write
				reply: ""    ;= what has come of a reply that is not whole yet
			]
			port/extra/reply: make string! 200
			; create the tcp port and set it to port/state/connection
			conn: context [
				scheme: none
				host:   spec/host
				port:   spec/port
				ref:    none
			]
			conn/scheme: either any [465 = spec/port 'smtps = port/scheme/name] ['tls]['tcp]
			conn/ref: as url! ajoin [conn/scheme "://" spec/host #":" spec/port]

			port/state: 'INIT
			port/extra/connection: conn: make port! conn
			
			conn/parent: port
			open conn ;-- open the actual tcp port
			
			; return the newly created and open port
			port
		]
		open?: func [
			port [port!]
		][
			not none? port/state
		]

		close: func [
			port [port!]
		][
			log-trace 'SMTP "Close"
			if open? port [
				close port/extra/connection
				port/extra/connection/awake: none
				port/state: none
			]
			port
		]

		read: func [
			port [port!]
		][
			log-trace 'SMTP "Read"
		]

		write: func [
			port [port!]
			body [block!]
		][
			sync-write port body
		]
	]
	awake: func[event /local port type][
		port: event/port
		type: event/type
		log-trace 'SMTP ["SMTP-Awake event:" type]
		switch/default type [
			error [
				port/state: 'ERROR
				try [ close port/extra/connection ]
				true
			]
			close [
				port/state: 'CLOSE
				true
			]
		][
			sync-smtp-handler :event
		]
	]
]

sys/make-scheme/with [
	name: 'smtps
	title: "Simple Mail Transfer Protocol Secure"
	spec: make spec [
		port: 465
	]
] 'smtp