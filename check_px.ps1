Add-Type -AssemblyName System.Drawing
$b = [System.Drawing.Bitmap]::FromFile('D:\rijiben\icon_src.png')
$pts = @( @(5,5), @(60,60), @(1500,1500), @(760,40) )
foreach ($p in $pts) {
    $c = $b.GetPixel($p[0], $p[1])
    "{0},{1} -> A={2} R={3} G={4} B={5}" -f $p[0], $p[1], $c.A, $c.R, $c.G, $c.B
}
$b.Dispose()