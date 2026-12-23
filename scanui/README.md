Layar Compose yang dipakai bersama: pembuka beranimasi (`splash/`) dan "Atur scan" (`scan/`). Dikompilasi langsung ke
dalam aplikasi Android dan Windows lewat `srcDir`, jadi tampilannya sama di kedua platform. Hanya memakai API Compose
umum: jangan impor `android.*` atau `java.awt.*` di sini.
