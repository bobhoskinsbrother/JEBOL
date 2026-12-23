Rebol [
	title: "A client of a TLS server that never shakes hands"
	purpose: {
		Run with the certificate fixtures at the root of the files it is given.
		The server is one the host opens whole, which lets go of such a client
		after thirty seconds.
	}
]

server: open [
	scheme: 'tls
	port: 0
	listen: 127.0.0.1
	config: [
		certificates: [%/localhost-rsa.pem %/test-intermediate.pem]
		private-key: %/localhost-rsa.key
	]
]
silent: open join tcp://127.0.0.1: query server/state/tcp-port 'local-port
heard: copy []
silent/awake: func [event] [
	append heard event/type
	switch event/type [
		lookup [open event/port]
		connect [read event/port]
	]
	to logic! find [close error] event/type
]
started: now/precise
wait [silent 60]
took: to integer! difference now/precise started
print mold reduce ['let-go-of to logic! find heard 'close 'after-its-time all [took >= 25 took < 50]]
