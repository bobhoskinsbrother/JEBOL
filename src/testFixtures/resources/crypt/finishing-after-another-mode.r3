Rebol []
show: func [label code /local r][
    r: try code
    print [reduce label "|" either error? :r [mold reduce [r/type r/id r/arg1 r/arg2]] [copy/part mold/flat :r 200]]
]
key: #{000102030405060708090A0B0C0D0E0F}
iv: #{101112131415161718191A1B}
m20: #{000102030405060708090A0B0C0D0E0F10111213}
fresh: func [c][open make port! compose [scheme: 'crypt algorithm: (to lit-word! c) key: (key) init-vector: (iv)]]
cs: [aes-128-ecb aes-128-cbc aes-128-gcm aes-128-ccm chacha20 chacha20-poly1305 des_ecb camellia-128-cbc]
foreach c cs [
    foreach d cs [
        if all [c <> d find system/catalog/ciphers c find system/catalog/ciphers d] [
            foreach t either all [c = 'aes-128-gcm not find [aes-128-ccm chacha20-poly1305] d] [[0]] [[0 8]] [
                show ["take" c d t] [p: fresh c modify p 'tag-length t modify p 'algorithm d write p m20 reduce [take p take p]]
                show ["empty" c d t] [p: fresh c modify p 'tag-length t modify p 'algorithm d write p #{} reduce [read p (write p m20 read p) take p]]
                show ["part then take" c d t] [p: fresh c modify p 'tag-length t modify p 'algorithm d write p #{0102} write p #{} reduce [read p take p take p]]
                show ["part, take, write" c d t] [p: fresh c modify p 'tag-length t modify p 'algorithm d write p #{0102} take p write p m20 reduce [read p take p]]
            ]
        ]
    ]
]
foreach c [aes-128-ecb aes-128-gcm chacha20-poly1305] [
    if find system/catalog/ciphers 'aes-128-ccm [
        show ["through" c] [
            p: fresh 'aes-128-ccm modify p 'algorithm c modify p 'algorithm 'camellia-128-cbc write p m20 reduce [take p take p]
        ]
    ]
]
