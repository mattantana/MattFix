# Como subir o MattFix completo para o GitHub

Este pacote já está limpo: não contém chave de assinatura, APKs, `local.properties` nem pastas de compilação.

## Opção 1: pelo site do GitHub

1. Extraia o ZIP.
2. Abra o repositório vazio `mattantana/MattFix` no GitHub.
3. Clique em **uploading an existing file**.
4. Arraste **o conteúdo de dentro da pasta `MattFix`** para a área de envio. Não arraste a pasta externa, para os arquivos não ficarem dentro de outra pasta `MattFix`.
5. Confira se aparecem `README.md`, `app`, `gradle`, `gradlew` e os demais arquivos.
6. Em **Commit changes**, escreva `Adiciona código-fonte do MattFix v1.2.1` e confirme.

## Opção 2: pelo VS Code e Git

1. Extraia o ZIP e abra a pasta `MattFix` no VS Code.
2. Abra o terminal integrado e execute:

```bash
git init
git branch -M main
git add .
git status
git commit -m "Adiciona código-fonte do MattFix v1.2.1"
git remote add origin https://github.com/mattantana/MattFix.git
git push -u origin main
```

Antes do commit, confira o `git status`: não devem aparecer `keystore`, arquivos `.keystore`, `.jks`, APKs ou `local.properties`.
