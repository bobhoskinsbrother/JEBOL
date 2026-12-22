Rebol []
show: func [label code /local r][
    r: try code
    print [reduce label "|" either error? :r [mold reduce [r/type r/id type? r/arg1 r/arg2]] [copy/part mold/flat :r 200]]
]
key: #{000102030405060708090A0B0C0D0E0F}
iv: #{101112131415161718191A1B}
m: func [n /local b][b: copy #{} repeat i n [append b i] b]
fresh: func [c][make port! compose [scheme: 'crypt algorithm: (to lit-word! c) key: (key) init-vector: (iv)]]
show ["open key empty"] [type? open [scheme: 'crypt algorithm: 'aes-128-ecb key: #{}]]
show ["open key empty text"] [type? open [scheme: 'crypt algorithm: 'aes-128-ecb key: ""]]
show ["open key integer"] [type? open [scheme: 'crypt algorithm: 'aes-128-ecb key: 5]]
show ["open iv text"] [type? open [scheme: 'crypt algorithm: 'aes-128-ecb init-vector: "abc"]]
show ["open iv empty"] [type? open [scheme: 'crypt algorithm: 'aes-128-ecb init-vector: #{}]]
show ["modify key empty"] [p: open fresh 'aes-128-ecb write p m 16 reduce [modify p 'key #{} read p (write p m 16 read p)]]
show ["modify key integer"] [p: open fresh 'aes-128-ecb write p m 16 reduce [modify p 'key 5 read p]]
show ["modify iv empty"] [p: open fresh 'aes-128-gcm reduce [port? modify p 'iv #{} (write p m 5 read p)]]
show ["modify iv text"] [p: open fresh 'aes-128-gcm write p m 5 reduce [modify p 'iv "abc" read p]]
show ["modify direction bad"] [p: open fresh 'aes-128-ecb write p m 16 reduce [modify p 'direction 'sideways read p]]
show ["modify direction string"] [p: open fresh 'aes-128-ecb write p m 16 reduce [modify p 'direction "decrypt" read p]]
show ["modify algorithm string"] [p: open fresh 'aes-128-ecb write p m 16 reduce [modify p 'algorithm "aes-128-ecb" read p]]
show ["modify tag"] [p: open fresh 'aes-128-ecb write p m 16 reduce [port? modify p 'tag-length 8 read p]]
foreach c [aes-128-ecb chacha20 des_ecb aes-128-cbc][
    if find system/catalog/ciphers c [
        foreach sizes [[5 15] [5 3 40] [16 5 11] [5 30] [5 60 3] [33 33]][
            show ["pieces" c sizes] [p: open fresh c collect [foreach n sizes [write p m n keep any [read p 'none]] keep any [take p 'none]]]
        ]
    ]
]
foreach c [aes-128-gcm aes-128-ccm chacha20-poly1305][
    if find system/catalog/ciphers c [
        foreach aad [0 4][
            foreach sizes either all [aad > 0 c = 'aes-128-ccm] [[[20] [20 20] [4 20] [0 20] [20 0]]] [[[20] [3 20] [20 20] [4 20] [20 2] [0 20] [20 0]]][
                show ["unread" c aad sizes] [p: open fresh c modify p 'tag-length 8 modify p 'aad-length aad foreach n sizes [write p m n] reduce [read p take p take p]]
                show ["reads between" c aad sizes] [p: open fresh c modify p 'tag-length 8 modify p 'aad-length aad collect [foreach n sizes [write p m n keep any [read p 'none]] keep any [take p 'none]]]
                show ["takes between" c aad sizes] [p: open fresh c modify p 'tag-length 8 modify p 'aad-length aad collect [foreach n sizes [write p m n keep any [take p 'none]] keep any [take p 'none]]]
                show ["updates between" c aad sizes] [p: open fresh c modify p 'tag-length 8 modify p 'aad-length aad collect [foreach n sizes [write p m n update p] keep any [read p 'none]]]
            ]
        ]
        foreach t [0 1 3 4 5 12 16 17][
            show ["tag" c t] [p: open fresh c modify p 'tag-length t write p m 20 reduce [read p take p]]
        ]
        show ["no vector" c] [p: open make port! compose [scheme: 'crypt algorithm: (to lit-word! c) key: (key)] modify p 'tag-length 8 write p m 20 reduce [read p take p (write p m 20 read p)]]
    ]
]
