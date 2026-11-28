param([string]$Output = (Join-Path $PSScriptRoot '..\res\drawable'))
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing
$palettes=@(
 @{Name='wallpaper';Top='#071525';Bottom='#176875';Light='#3297A1';Dark='#0C3A51'},
 @{Name='wallpaper_forest';Top='#120D25';Bottom='#433076';Light='#8C62B7';Dark='#25264F'},
 @{Name='wallpaper_arches';Top='#151825';Bottom='#795434';Light='#B9824B';Dark='#313B48'}
)
foreach($palette in $palettes){
 $bitmap=[Drawing.Bitmap]::new(1920,1080)
 $canvas=[Drawing.Graphics]::FromImage($bitmap)
 $canvas.SmoothingMode=[Drawing.Drawing2D.SmoothingMode]::AntiAlias
 $rect=[Drawing.Rectangle]::new(0,0,1920,1080)
 $gradient=[Drawing.Drawing2D.LinearGradientBrush]::new($rect,[Drawing.ColorTranslator]::FromHtml($palette.Top),[Drawing.ColorTranslator]::FromHtml($palette.Bottom),90.0)
 $canvas.FillRectangle($gradient,$rect)
 $gradient.Dispose()
 $light=[Drawing.ColorTranslator]::FromHtml($palette.Light)
 $glow=[Drawing.SolidBrush]::new([Drawing.Color]::FromArgb(18,$light))
 for($ring=0;$ring -lt 9;$ring++){$size=1000-$ring*75;$canvas.FillEllipse($glow,[single](1420-$size/2),[single](390-$size/2),[single]$size,[single]$size)}
 $glow.Dispose()
 $random=[Random]::new(33)
 $stars=[Drawing.SolidBrush]::new([Drawing.Color]::FromArgb(65,225,239,246))
 for($i=0;$i -lt 42;$i++){$canvas.FillEllipse($stars,$random.Next(40,1880),$random.Next(30,550),2,2)}
 $stars.Dispose()
 for($layer=0;$layer -lt 4;$layer++){
  $points=[Collections.Generic.List[Drawing.PointF]]::new()
  $points.Add([Drawing.PointF]::new(0,1080))
  for($x=0;$x -le 1920;$x+=120){$y=630+$layer*105+[Math]::Sin($x/370.0+$layer*1.5)*62+[Math]::Cos($x/680.0+$layer)*48;$points.Add([Drawing.PointF]::new($x,$y))}
  $points.Add([Drawing.PointF]::new(1920,1080))
  $color=[Drawing.ColorTranslator]::FromHtml($palette.Dark)
  $brush=[Drawing.SolidBrush]::new([Drawing.Color]::FromArgb(55+$layer*38,$color))
  $canvas.FillPolygon($brush,$points.ToArray())
  $brush.Dispose()
 }
 $bitmap.Save((Join-Path $Output ($palette.Name+'.jpg')),[Drawing.Imaging.ImageFormat]::Jpeg)
 $canvas.Dispose();$bitmap.Dispose()
}
