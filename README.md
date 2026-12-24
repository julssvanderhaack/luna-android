# Luna para Android

Explorador de archivos para el móvil, hermano de [Luna de escritorio](https://github.com/julssvanderhaack/luna)
(Rust). Mismo nombre, mismo gato siamés y los mismos temas que Omarchy y que
[Sonata para Android](../sonata-android). En la mano está pensado para el dedo: accesos rápidos
al estilo de «Mis archivos» de Samsung y un menú de pulsación larga con las opciones del
escritorio. En **Samsung DeX** se ve y se maneja como Luna de escritorio.

| Inicio | Pulsación larga | Servidor SFTP |
|---|---|---|
| ![](docs/capturas/inicio.png) | ![](docs/capturas/menu.png) | ![](docs/capturas/servidor.png) |

![](docs/capturas/dex.png)

## Novedades de la v0.7

Lo último de Luna de escritorio (hasta la 0.9.3.3):

![](docs/capturas/tarjetas.png)

- **Tarjetas**, la otra forma de ver los iconos: las fotos enteras, las primeras líneas de los
  textos y lo demás con el dibujo de su tipo y su extensión; debajo del nombre, lo que ocupa y de
  cuándo es. Al hacer los iconos más pequeños también se juntan. Se eligen en *Ajustes → Iconos de
  los archivos* (en DeX, *Ajustes → Apariencia → Ventana*); en el móvil se ven en la cuadrícula y
  en los recientes de Inicio.
- **Varias ventanas en DeX**: con Luna a la vista, su icono abre otra (si está minimizada, la
  recupera); también Ctrl+N y *Luna → Ventana nueva*. Se copia, se corta y se arrastra de una a
  otra. Las pestañas que vuelven al abrir Luna son las de la primera ventana.
- **Propiedades de una unidad**, con clic derecho en la barra lateral: lo ocupado, lo libre y la
  capacidad.
- El menú de un APK dice **Instalar**, que es lo que hace.
- Los nombres largos se parten por el punto, y no a mitad de la extensión.

## Novedades de la v0.6

### Luna en DeX, como en el ordenador

Con el móvil en DeX (o en cualquier otra pantalla que no sea la suya) Luna cambia sola a la
ventana de la versión de escritorio, con las mismas medidas, iconos y letras (Ubuntu y
JetBrains Mono); al desconectarlo vuelve a la del móvil con las mismas pestañas. Se puede dejar
puesta siempre, o nunca, en *Ajustes → Aspecto de escritorio*.

- **La ventana**: barra lateral con lugares, etiquetas, marcadores, unidades y red; pestañas con
  el color de lo que son; ruta por carpetas, con la lista de las de al lado en cada flecha, o
  escrita (Ctrl+L); barra de estado; y seis vistas: Iconos, Compacta, Lista, Lista detallada,
  Árbol y Columnas (Ctrl+1…6).
- **Dos paneles** (F3) y arrastrar de uno a otro, a una carpeta, a una pestaña, a la ruta o a los
  marcadores. También a las ventanas de otras aplicaciones, y desde ellas.
- **Ratón**: clic derecho con el menú de cada cosa, rectángulo de selección, Ctrl y Mayús para
  sumar, clic central para abrir en otra pestaña y Ctrl+rueda para el tamaño de los iconos.
- **Teclado**: los atajos de Luna de escritorio, con la lista en *Luna → Atajos de teclado*; la
  **paleta de comandos** (Ctrl+Mayús+P); *Ir a una carpeta* (Ctrl+P); escribir para saltar a un
  archivo; y Espacio para la vista previa.
- **Panel de búsqueda** (Ctrl+F) por nombre o por contenido, con las líneas donde aparece,
  palabra completa, expresiones regulares y filtros. Los resultados se arrastran y tienen su menú.
- Copiar y pegar **entre Luna y las demás aplicaciones**.

### Red (v0.6.1)

- **Android 17** no deja que una aplicación use la red local sin permiso, ni para conectarse a
  un equipo ni para que otro entre: no da ningún error, la conexión simplemente no llega. Luna lo
  pide ahora al encender el servidor SFTP y al abrir un servidor de tu red; antes solo lo pedía
  *Buscar servidores en tu red*, y sin él el servidor parecía encendido y no entraba nadie.
- Lo que falla al conectar se explica: el servidor no contesta, no acepta conexiones en ese
  puerto o no se encuentra su nombre. Antes algunos de esos fallos salían como contraseña
  incorrecta.

### Copias

- **Varias a la vez**, con la velocidad, su gráfica, lo que falta y el historial en
  *Operaciones*. Siguen al salir de Luna o apagar la pantalla, con su notificación.
- **No dejan nada a medias**: cada archivo se escribe con otro nombre y solo pasa al suyo cuando
  está entero, incluso al reemplazar. Antes de empezar se mira si cabe (y si la unidad, FAT32,
  admite archivos de más de 4 GB), y al mover a un USB se comprueba que está escrito antes de
  borrar el original.
- Cancelar conserva lo que ya estaba hecho y deja deshacerlo. Lo que falla se dice archivo por
  archivo, sin parar los demás.

### Organizar

- **Etiquetas de color y Destacados**, que siguen a los archivos al moverlos o renombrarlos.
- **Buscar duplicados** por su contenido y **Comparar carpetas** (también con un servidor), para
  copiar lo que falta en un lado o sincronizar los dos.
- **Agrupar** por tipo, por fecha o por meses, y **lo que ocupa cada carpeta** en las listas.
- **Renombrar en lote** como en el escritorio: buscar y reemplazar (con expresiones regulares),
  añadir texto, plantillas con `{nombre}`, `{n}` y `{fecha}`, y mayúsculas o minúsculas.
- **Pestañas fijas y espacios de trabajo**; se recupera la última cerrada, y las que había al
  volver a abrir Luna.
- La **papelera se vacía sola** de lo que lleve más días de los que digas.
- **Extraer en…** otra carpeta, y varios comprimidos a la vez.

### Con las demás aplicaciones

- «Abrir con» **Luna** para textos, código y comprimidos, y para abrir una carpeta desde otra
  aplicación. **Compartir → Guardar en Luna** guarda en cualquier carpeta, USB o servidor lo que
  otra aplicación comparta. También se pega lo que otra haya copiado.

### Aspecto

- **Icono nuevo**, y los **iconos de archivo del escritorio**: cada lenguaje con sus letras y su
  color (se puede volver a los de antes en Ajustes).
- **35 temas más**, los de Luna de escritorio: Ayu, Dracula, One Dark, Solarized… 62 en total.
- Vista previa de **código en color**, y en Markdown casillas, tachados y enlaces que se abren.
- La búsqueda entiende `*`, `?` y `[a-z]`, filtra por tipo y, al cerrarla, la carpeta sigue por
  donde estaba.

## Novedades de la v0.5

Lo que tenía Luna de escritorio y le faltaba al móvil:

- **Papelera** en cada almacenamiento (`.Trash-luna` en el interno y en cada USB/SD, con el
  formato freedesktop del PC): Eliminar mueve ahí y se puede deshacer; *Ajustes → Papelera*
  o *Inicio → Papelera* para restaurar a su sitio o vaciar. «Eliminar definitivamente…»
  sigue estando a mano. Se puede apagar en Ajustes.
- **Deshacer y rehacer** (⋮ de la carpeta, o «Deshacer» en el aviso) de copiar, mover,
  renombrar, enviar a la papelera, crear, comprimir y extraer.
- **Conflictos al pegar**: si algo ya existe, Luna pregunta —Reemplazar (o *Combinar* para
  carpetas), Conservar ambos u Omitir, con «lo mismo con los demás»— en vez de renombrar
  siempre a «nombre (2)».
- **Pestañas**: «Abrir en una pestaña nueva» en la pulsación larga, ⋮ → Nueva pestaña, y el
  botón de pestañas para saltar entre ellas o cerrarlas. Cada pestaña recuerda su recorrido.
- **Copiar a… / Mover a…** con selector de carpeta (almacenamientos, favoritos y servidores).
- **Renombrar en lote**: reemplazar texto o numerar, con vista previa de cómo quedará
  (los intercambios de nombre funcionan).
- **Más vistas**: lista, compacta, detallada (tamaño, fecha y tipo), cuadrícula y **árbol**
  desplegable, como en el escritorio.
- **Búsqueda con filtros**: dentro de los archivos (texto), por fecha y por tamaño.
- **Ir a una carpeta** (al estilo zoxide): escribe parte del nombre y salen las carpetas que
  más visitas; también se puede editar la ruta tocando la última miga de pan.
- **Vista previa en Luna** («Abrir en Luna» en Ajustes): textos y código, **Markdown**
  renderizado, **PDF** página a página, **documentos de Office/LibreOffice** (texto y
  portada), **comprimidos** (navegar dentro y abrir o extraer un archivo suelto) y **audio**
  (30 s de la mitad con carátula). Se desliza entre los archivos de la carpeta.
- **Comprimir y extraer** zip, tar.gz, tar.xz y 7z (antes solo zip).
- **Cifrado OpenPGP** compatible con gpg y Kleopatra: cifrar con contraseña (AES-256) o para
  claves públicas, descifrar `.gpg`/`.pgp`/`.asc` con contraseña o con tu clave secreta.
  Las claves se importan en *Ajustes → Claves OpenPGP*. Las carpetas se cifran como `.tar.gpg`.
- **Imágenes**: girar a izquierda/derecha, reducir tamaño y convertir a JPG/PNG/WebP
  (copia, conservando el EXIF en JPEG).
- **Permisos**: Propiedades enseña permisos, propietario y grupo, y «Cambiar permisos…»
  (lectura/escritura/ejecución, setuid/setgid/sticky, octal, recursivo) donde Android deja.
- **Qué ocupa espacio**: tamaño de cada carpeta y archivo, ordenado, con barras.
- **SMB y FTP/FTPS** además de SFTP: carpetas compartidas de Windows y NAS (usuario,
  `DOMINIO\usuario` o invitado) y FTP con TLS explícito.
- **Servidores de la red**: Luna busca por mDNS servidores SFTP, SMB y FTP en tu Wi-Fi
  (incluida Luna de escritorio o otro móvil con Luna) y los enseña en Inicio y en el menú
  lateral para conectar con un toque.
- **Inglés**: *Ajustes → Idioma* (Automático, Español, English). Por defecto, español si el
  móvil está en español e inglés si no. Los textos que ya tenía Luna de escritorio se reutilizan.

## Qué hace (v0.4)

- **Menú lateral** (☰): Inicio, Carpeta personal (`/storage/emulated/0`, la «home» del
  móvil), **Raíz** (`/`), cada USB/SD, los accesos rápidos, favoritos, servidores y ajustes.
  Desde `/` se baja por el árbol como en el PC (`/storage/emulated/0`, `/system`…); las
  carpetas que Android no deja listar se completan con las que sí se pueden abrir (`system`,
  `vendor`, `etc`…) y con el camino a cada volumen (`storage` → `emulated` → `0`); las que
  Android bloquea (`data`…) no aparecen. Las migas de pan empiezan siempre en `/`.
- **Inicio**: recientes (sin archivos de apps, ocultos ni `Android/`), accesos rápidos a
  Cámara, Descargas, Imágenes, Vídeos, Audio, Documentos, APK y Comprimidos, almacenamiento
  con espacio libre, favoritos y red.
- **Pendrives, discos USB y tarjetas SD** aparecen solos al conectarlos (y se van al
  quitarlos), con su espacio. Se navegan y escriben como el almacenamiento interno.
  Android no deja a las apps desmontar: el botón de expulsar abre los ajustes de almacenamiento.
- **Pulsación larga** (o ⋮ en cada fila): Abrir, Abrir con…, **Abrir como…** (texto, imagen,
  audio, vídeo, PDF u otro), Compartir, Seleccionar, Copiar, Cortar, Renombrar, Eliminar,
  Extraer aquí (zip), Comprimir…, favoritos, Abrir la carpeta que lo contiene, Copiar ruta y
  Propiedades. Selección múltiple con barra de Copiar / Mover / Compartir / Eliminar / Más;
  también desde ⋮ → **Selección múltiple**, que entra en el modo sin nada marcado para ir
  tocando archivos, o ⋮ → Seleccionar todo.
- Copiar y mover entre cualquier sitio: interno ↔ USB ↔ servidores SFTP. Los nombres que ya
  existen pasan a «nombre (2)», como al pegar en el escritorio. Progreso con cancelar.
- Lista o cuadrícula (recordado aparte para fotos/vídeos y para carpetas), ordenar por
  nombre natural / fecha / tamaño / tipo, ocultos, búsqueda en subcarpetas sin distinguir
  acentos, migas de pan, tirar para recargar. Miniaturas de fotos, vídeos, carátulas, PDF y APK.
- **Visor de fotos propio**: tocar una foto la abre en Luna, sin pasar por la galería. Se
  desliza entre las fotos de la carpeta, se amplía pellizcando o con doble toque (hasta 8×) y
  los GIF/WebP animados se mueven. JPEG, PNG, WebP, GIF, HEIC, BMP, ICO, DNG y AVIF; también
  desde servidores SFTP (hasta 100 MB).
- **Propiedades con metadatos**: en fotos, resolución, formato, compresión (calidad JPEG
  estimada, progresiva, submuestreo; PNG/WebP con o sin pérdida), profundidad, EXIF de la
  cámara y GPS con «Ver en el mapa»; en vídeo y audio, duración, contenedor, bitrate y, por
  pista, códec, resolución, fps, HDR, frecuencia, canales e idioma, además de las etiquetas.
- **Cliente SFTP**: servidores guardados con contraseña (o pedida cada vez) o clave privada
  (`id_ed25519`, `id_rsa`… con frase opcional). La huella del servidor se enseña la primera
  vez y se avisa si cambia. Los archivos remotos se abren descargándolos a la caché.
- **Servidor SFTP en el móvil** para que el PC entre: `sftp://luna@<ip>:2222/` en Nautilus o
  en Luna de escritorio, o `sftp -P 2222 luna@<ip>`. Contraseña aleatoria fácil de teclear,
  claves públicas autorizadas, carpeta raíz (interno o un USB), modo solo lectura. Solo SFTP:
  sin terminal ni redirección de puertos. Notificación con «Detener». Mientras está
  encendido se anuncia en la red (mDNS, `_sftp-ssh._tcp`): Luna de escritorio lo muestra
  solo en *Red* como «Luna en <tu móvil>». Su pantalla dice quién se ha conectado y, si alguien
  no entra, por qué: la contraseña, una clave sin autorizar o una huella que el PC no reconoce.
- Los 27 temas de Omarchy, editor de temas e importar/exportar `colors.toml` (de Sonata). Los
  colores de cada tipo de archivo salen de los colores de terminal del tema.

## Rápido en cualquier móvil (v0.3)

- **Miniaturas**, de la fuente más rápida a la más lenta:
  1. memoria (tamaño según la RAM que Android da a la app);
  2. la miniatura que Android ya tiene (`Pictures/.thumbnails`), que la galería suele haber
     hecho: una carpeta de la cámara aparece casi al instante;
  3. la vista previa EXIF que llevan las fotos de cámara (unos 512×384), sin descodificar
     megas de foto;
  4. la caché en disco de Luna (`cache/thumbs`, hasta 200 MB), así cada archivo se
     descodifica una sola vez;
  5. descodificar el archivo, ya al tamaño de la celda y no mayor, en hilos de baja
     prioridad para que el desplazamiento no espere.
- **Carpetas grandes**: una sola llamada al sistema por archivo en vez de cinco y el nombre
  se normaliza una vez, no en cada comparación al ordenar. Una carpeta de 2000 archivos pasa
  de ~4,3 s a ~0,2 s en el emulador.
- **Volver atrás es instantáneo**: se enseña la última lista de la carpeta mientras se lee
  la nueva y se recupera la posición en la que estabas. Sin ruedita de carga si la carpeta
  tarda menos de un cuarto de segundo.
- `profileinstaller`: el perfil de arranque de Compose se compila también al instalar el APK
  a mano (Google Play lo hace solo).

Medido en el emulador (x86, gráficos por software, más lento que cualquier móvil), carpeta
con fotos de 12 MP:

| | v0.2 | v0.3 |
|---|---|---|
| Carpeta de 2000 archivos | 4,3 s | 0,2–0,5 s |
| 10.ª miniatura, fotos de cámara, primera vez | 5,6 s | 0,5 s |
| 10.ª miniatura, segunda vez | 5,6 s | 0,16 s |
| Arranque en frío (mediana) | 2,1 s | 1,9 s |

## Compilar

Android 11+ (minSdk 30: el permiso «acceso a todos los archivos» es lo que deja usar los
USB por ruta). Kotlin + Compose, [Apache MINA SSHD](https://mina.apache.org/sshd-project/)
para el cliente y el servidor SFTP, [smbj](https://github.com/hierynomus/smbj) para SMB,
[Commons Net](https://commons.apache.org/proper/commons-net/) para FTP/FTPS,
[Commons Compress](https://commons.apache.org/proper/commons-compress/) + XZ para los
comprimidos y [Bouncy Castle](https://www.bouncycastle.org/) para OpenPGP.

```sh
JAVA_HOME=/opt/android-studio/jbr ./gradlew assembleDebug testDebugUnitTest
JAVA_HOME=/opt/android-studio/jbr ./gradlew assembleRelease   # firma con ~/.android/luna-release.properties
```

Los tests de JVM levantan el servidor de Luna y conectan el cliente de Luna contra él
(contraseña, clave pública, huella nueva y cambiada, solo lectura), además de copiar,
mover, comprimir y extraer de verdad, la papelera, los conflictos y el cifrado (incluido
abrir con `gpg` lo que cifra Luna y al revés, si `gpg` está instalado). `RemoteTest` prueba
SMB y FTP(S) contra servidores reales si se le dan con `LUNA_SMB=host:puerto:recurso:usuario:clave`,
`LUNA_FTP=host:puerto:usuario:clave` y `LUNA_FTPS=…`. `I18nTest` comprueba que cada texto
tiene su traducción en `app/src/main/assets/i18n/en.tsv`. `DeskTest` prueba lo que la ventana de
DeX calcula: qué cabe en la ruta, adónde llevan las flechas en cada vista, los colores del código…

`tools/import-omarchy-themes.sh` vuelve a copiar los temas instalados, y
`tools/import-desktop-themes.py ../luna` los que son solo de Luna de escritorio.

El aspecto de escritorio está en `ui/desk`: las medidas y los colores (`Look.kt`) y los iconos
(`LineIcons.kt`, `FileIcons.kt`) salen de los de Luna de escritorio (`theme.rs`, `lineicons.rs`,
`fileicons.rs`). Un dp en DeX es un punto allí.

## Pendiente

- Discos NTFS que el móvil no monta (haría falta libaums o similar).
- WebDAV y NFS; RAR (formato cerrado).
- Del escritorio no se han traído la terminal integrada, el estado de git, crear enlaces
  simbólicos (Android no deja en el almacenamiento compartido) ni lo propio de Windows. En DeX
  los botones de la ventana los pone Samsung.

## Licencia

GPL-3.0, como Luna de escritorio. Los temas son de sus autores: los de Omarchy, y los que vienen
del escritorio, en buena parte de [tinted-theming](https://github.com/tinted-theming/schemes)
(MIT). Los iconos de línea de DeX son de Folio (MIT), como en el escritorio. Letras:
[Ubuntu](https://design.ubuntu.com/font) (Ubuntu Font Licence 1.0) y
[JetBrains Mono](https://www.jetbrains.com/lp/mono/) (SIL OFL 1.1).
