# Candidato privado de validação — Agenda Serviços 0.1.0

Biblioteca local Java 17 em memória; não é servidor, sistema de persistência nem serviço comercial publicado.
Sem dependências de produção externas ao JDK; JUnit e plugins Maven são necessários somente ao desenvolvimento.
Não há licença autoral declarada: o ZIP serve exclusivamente para validação interna pelo titular. Nenhuma
permissão nova de redistribuição, integração comercial ou publicação é concedida pelo pacote.

Na raiz do repositório, com Python 3 e JDK 17 configurado, execute:

```sh
python3 scripts/candidato.py agenda-servicos-0.1.0-candidato.zip
python3 scripts/test_candidato.py
```

O ZIP inclui fontes, documentação, exemplos fictícios e manifesto SHA-256, sem JDK, binários,
credenciais ou dependências de teste. A criação exige destino inexistente e normaliza metadados e
ordem das entradas para reprodução byte a byte. O ZIP é escrito em diretório temporário privado
(arquivo modo 0600 em POSIX), fechado e publicado por link físico exclusivo no mesmo sistema de arquivos.
Falhas normais de gravação não deixam ZIP parcial no destino; arquivos concorrentes permanecem intactos.
Use diretório pai confiável e sistema de arquivos com suporte a links físicos. Uma interrupção abrupta
pode deixar temporários; não há garantia de durabilidade após queda de energia. Não é necessário acesso
à rede para o teste do consumidor.

Dentro do ZIP extraído em diretório descartável:

```sh
mkdir classes
javac --release 17 -encoding UTF-8 -d classes $(find src/main/java -name '*.java')
java --class-path classes examples/ExemploAgenda.java
java --class-path classes examples/MedirRelatorios.java
```

O exemplo verifica reserva, exportações (incluindo preservação das quebras de linha textuais no ICS) e cancelamento pela API pública. O benchmark mede cinco
repetições após dois aquecimentos de CSV, ICS de ocupação e contagem, incluindo checagens de quantidade.
Não mede inserção, latência em produção ou capacidade máxima. Para reverter, mantenha o ZIP anterior
e recompile as fontes daquela versão; dados são voláteis e não existe migração de persistência.
O consumidor deve prover armazenamento durável, autenticação, autorização, fuso e controle dos arquivos exportados
caso o produto integrado necessite desses recursos. IDs da exportação detalhada são locais à instância;
não misture calendários detalhados de instâncias diferentes com IDs iguais.
