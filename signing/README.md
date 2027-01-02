# Android signing

Keep the encrypted signing backup in private storage and the recovery password in a separate password manager. Do not commit either file here.

For trusted builds, configure two repository secrets in GitHub Settings → Secrets and variables → Actions. Set `SIGNING_RECOVERY_PASSWORD` to the GPG recovery password. From the root of the private backup repository, run the following command to upload the encrypted file as `SIGNING_KEYSTORE_GPG_BASE64`.

```sh
base64 < signing/debug.keystore.gpg | tr -d '\n' | gh secret set SIGNING_KEYSTORE_GPG_BASE64 --repo palm-te/jotgun
```

Pull requests use a temporary debug key. Tag releases require both secrets and a matching signing certificate. Check the certificate fingerprint in the workflow before distributing an update.
