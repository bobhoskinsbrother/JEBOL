Rebol []
show: func [label code /local r][
    set/any 'r try code
    print [reduce label "|" either error? :r [mold reduce [r/type r/id r/arg1 r/arg2]] [copy/part mold/flat :r 150]]
]
print ["ciphers" mold/flat system/catalog/ciphers]
print ["handles" mold/flat system/catalog/handles]
foreach c [aes-128-ecb aes-128-gcm aes-256-gcm aes-128-cbc aes-128-ccm aria-128-ecb aria-128-gcm camellia-128-ecb chacha20 chacha20-poly1305 des_ecb des3_cbc nonsense][
    show ["open" c] [p: open [scheme: 'crypt algorithm: c key: #{000102030405060708090A0B0C0D0E0F}] type? p]
    show ["url" c] [p: open to url! join "crypt:" c type? p]
    show ["modify" c] [p: open crypt:aes-128-ecb r: modify p 'algorithm c either port? r ['port] [r]]
    if find system/catalog/ciphers c [show ["after modify" c] [p: open crypt:aes-128-ecb modify p 'algorithm c modify p 'key #{000102030405060708090A0B0C0D0E0F} modify p 'init-vector #{000102030405060708090A0B} write p #{00112233445566778899AABBCCDDEEFF} read p]]
]
show ["rc4 bare"] [rc4]
show ["rc4 key"] [type? rc4/key #{0102}]
show ["rc4 key empty"] [type? rc4/key #{}]
show ["rc4 stream on an integer"] [rc4/stream 1 #{01}]
show ["rc4 stream on another key"] [rc4/stream (ecdh/init none 'secp256r1) #{01}]
