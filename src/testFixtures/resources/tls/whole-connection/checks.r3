Rebol [
	title: "TLS on a host that opens each secure connection whole"
	purpose: {
		Run with the certificate fixtures at the root of the files it is given,
		trusting test-root alone, and compare what it prints with checks.txt.
	}
]

said: copy []

ask-own-server: func [certificates [block!] /local server port-number client] [
	said: copy []
	server: open compose/deep [
		scheme: 'tls
		port: 0
		config: [
			certificates: [(certificates)]
			private-key: %/localhost-rsa.key
		]
	]
	port-number: query server/state/tcp-port 'local-port
	client: open join tls://localhost: port-number
	client/awake: func [event] [
		append said event/type
		switch event/type [
			connect [write event/port "GET / HTTP/1.0^M^/^M^/"]
			wrote [read event/port]
			read [
				append said to logic! find to string! event/port/data "Hello from Rebol using TLS v1.3"
				close event/port
				return true
			]
			error [append said form event/port/extra/error/arg1 return true]
		]
		false
	]
	wait [client 10]
	close server/state/tcp-port
	said
]

print mold reduce [
	'trusted ask-own-server [%/localhost-rsa.pem %/test-intermediate.pem]
	'other-host ask-own-server [%/other-host.pem %/test-intermediate.pem]
	'self-signed ask-own-server [%/self-signed.pem]
]

listener: open tcp://:0
listener/awake: func [event] [false]
plain: open join tcp://127.0.0.1: query listener 'local-port
plain/awake: func [event] [
	if event/type = 'lookup [open event/port]
	event/type = 'connect
]
wait [plain 10]
upgrade-refused: none
upgraded: open compose [scheme: 'tls conn: (plain)]
upgraded/awake: func [event] [
	if event/type = 'error [upgrade-refused: form event/port/extra/error/arg1]
	true
]
wait [upgraded 10]
close plain
close listener
print mold reduce ['upgrade upgrade-refused]
