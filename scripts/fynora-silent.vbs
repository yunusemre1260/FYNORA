Option Explicit
' FYNORA gizli baslatici.
' Kisayoldan cagrilir; konsol penceresi acmadan start-demo.ps1'i arka planda
' calistirir. Yonetici izni gerektirmez. start-demo.ps1 servisleri hazir
' ettiginde tarayiciyi acar, hata olusursa log birakir ve kullaniciya dialog gosterir.
Dim fso, shell, scriptDir, ps1, cmd
Set fso = CreateObject("Scripting.FileSystemObject")
Set shell = CreateObject("WScript.Shell")
scriptDir = fso.GetParentFolderName(WScript.ScriptFullName)
ps1 = scriptDir & "\start-demo.ps1"
If Not fso.FileExists(ps1) Then
  MsgBox "FYNORA baslatma betigi bulunamadi:" & vbCrLf & ps1 & vbCrLf & vbCrLf & _
         "Proje klasorunun eksiksiz oldugundan emin olun.", 16, "FYNORA"
  WScript.Quit 1
End If
' Not: -ExecutionPolicy RemoteSigned yalnizca bu islem icin gecerlidir; kullanicinin
' kalici ExecutionPolicy ayari degistirilmez. Bypass kullanilmaz.
cmd = "powershell.exe -NoProfile -WindowStyle Hidden -ExecutionPolicy RemoteSigned -File """ & ps1 & """"
shell.Run cmd, 0, False
