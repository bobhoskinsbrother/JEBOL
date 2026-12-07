;; Rebol declares the schemes in sys-ports.reb's INIT-SCHEMES -- thirteen of
;; them, with their specs, their init functions and their awake handlers --
;; so that is what registers them. Five of those declarations used to be
;; text out again in boot files beside this one, which is how CALLBACK,
;; CLIPBOARD, SERIAL and UDP came to be declared in a file this build loads
;; and registered nowhere.
;;
;; Registering a name is not claiming a device. None of these declarations
;; carries an actor -- Rebol's actors are in the C and JEBOL's are in Java,
;; dispatched by scheme name either way -- so a name with nothing behind it
;; opens to a refusal that says which device is missing, which is what Rebol
;; does on a build with no clipboard compiled into it.
;;
;; INIT-SCHEMES also opens the standard ports on its last four lines, INPUT
;; and CALLBACK included; both were none here until it ran. It wires
;; DECODE-URL on its first line too, which is why that is not done here.
;;
;; This runs before the first borrowed file that registers a scheme of its
;; own. SYSTEM/SCHEMES is a block until INIT-SCHEMES turns it into an object,
;; and MAKE-SCHEME called against the block leaves an entry of a shape the
;; last line of INIT-SCHEMES cannot read back.
sys/init-schemes

;; BUNDLED is this build's own and Rebol has no equivalent: it fetches a
;; module over the wire where this one reads it out of itself.
sys/make-scheme [title: {Modules bundled with this build} name: 'bundled]

;; NOTIFICATION is this build's own too (decision 82): Rebol shows no
;; notification of any kind. A click and a dismissal reach the port's own
;; awake; the scheme's answers true for a script that sets none.
sys/make-scheme [title: {Notifications} name: 'notification awake: func [event] [true]]

;; LOCATION is this build's own (goal 2g): Rebol has no location of any
;; kind. READ waits for one position as long as SPEC/TIMEOUT, as the network
;; schemes wait; an open port's moves reach its own awake.
sys/make-scheme [title: {Location} name: 'location awake: func [event] [true]
    spec: make system/standard/port-spec-head [timeout: 30]
]

;; CAMERA is this build's own (goal 2h): Rebol has no camera of any kind.
;; READ takes one still, waiting as long as SPEC/TIMEOUT; SIZE and RATE ask
;; for the nearest mode the camera has; an open port's frames reach its own
;; awake as read events, and COPY takes the newest.
sys/make-scheme [title: {Camera} name: 'camera awake: func [event] [true]
    spec: make system/standard/port-spec-head [timeout: 30 size: none rate: none]
]
