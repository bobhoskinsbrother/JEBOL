Rebol [title: "JEBOL Devtools"]

secure (compose/deep [file [allow read] (system/options/data) allow])

do %tools.reb

given: any [system/options/args []]
tools-jar: find-tools all [given/1 to-rebol-file given/1]
unless tools-jar [print "Cannot find jebol-devtools.jar." quit/return 1]
jdk-home: find-java
unless jdk-home [print ajoin ["The dev tools require JDK " oldest-java " or later."] quit/return 1]

explanation: copy ""
status: call/wait/output/error reduce [
    to-local-file jdk-home/bin/(name-program "java")
    "-jar" to-local-file tools-jar "start-service"
] explanation explanation
unless zero? status [print trim explanation quit/return status]

do %window.reb
open-owner-workbench/reopen tools-jar none
