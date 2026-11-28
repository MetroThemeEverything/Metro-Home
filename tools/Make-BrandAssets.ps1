param([string]$ProjectRoot = (Join-Path $PSScriptRoot '..'))
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing
$ProjectRoot=(Resolve-Path $ProjectRoot).Path
$store=Join-Path $ProjectRoot 'store-assets'
New-Item -ItemType Directory -Force $store | Out-Null
function Draw-Logo($Canvas,[single]$Left,[single]$Top,[single]$Scale) {
 $brush=[Drawing.SolidBrush]::new([Drawing.Color]::White)
 foreach($rect in @(@(18,18,72,30),@(18,58,32,32),@(58,58,13,13),@(77,58,13,13),@(58,77,13,13),@(77,77,13,13))){$Canvas.FillRectangle($brush,[single]($Left+$rect[0]*$Scale),[single]($Top+$rect[1]*$Scale),[single]($rect[2]*$Scale),[single]($rect[3]*$Scale))}
 $brush.Dispose()
}
$icon=[Drawing.Bitmap]::new(512,512)
$g=[Drawing.Graphics]::FromImage($icon);$g.Clear([Drawing.ColorTranslator]::FromHtml('#087F90'));Draw-Logo $g 0 0 (512.0/108)
$icon.Save((Join-Path $store 'icon-512.png'),[Drawing.Imaging.ImageFormat]::Png);$g.Dispose();$icon.Dispose()
$banner=[Drawing.Bitmap]::new(320,180)
$g=[Drawing.Graphics]::FromImage($banner);$g.Clear([Drawing.ColorTranslator]::FromHtml('#087F90'));$g.TextRenderingHint=[Drawing.Text.TextRenderingHint]::AntiAliasGridFit
Draw-Logo $g 12 42 .86
$font=[Drawing.Font]::new('Segoe UI Light',29,[Drawing.FontStyle]::Regular,[Drawing.GraphicsUnit]::Pixel)
$brush=[Drawing.SolidBrush]::new([Drawing.Color]::White)
$g.DrawString('Metro',$font,$brush,116,52);$g.DrawString('Home',$font,$brush,116,88)
$small=[Drawing.Font]::new('Segoe UI',10,[Drawing.FontStyle]::Regular,[Drawing.GraphicsUnit]::Pixel)
$g.DrawString('YOUR TV. YOUR TILES.',$small,$brush,119,131)
$banner.Save((Join-Path $store 'banner-320x180.png'),[Drawing.Imaging.ImageFormat]::Png)
$banner.Save((Join-Path $ProjectRoot 'res\drawable\banner.png'),[Drawing.Imaging.ImageFormat]::Png)
$g.Dispose();$font.Dispose();$small.Dispose();$brush.Dispose();$banner.Dispose()
