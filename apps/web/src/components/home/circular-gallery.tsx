const images = [
 ['https://horizons-cdn.hostinger.com/7c1f02f6-995e-43bc-bfd0-5a5f307ddfb8/fe351b09de1e0e5e33d9b46d188644ed.jpg','GO SCRAP eco-stationery kit','01 / EVERYDAY ESSENTIALS'],
 ['https://horizons-cdn.hostinger.com/7c1f02f6-995e-43bc-bfd0-5a5f307ddfb8/ebf20d963fdf7df2ef647449aa07e136.jpg','Decorative pieces made with repurposed materials','02 / REIMAGINED OBJECTS'],
 ['https://horizons-cdn.hostinger.com/7c1f02f6-995e-43bc-bfd0-5a5f307ddfb8/02e8a01233abde65e4097a762ac63ea0.jpg','Playful keychains made from cork','03 / CORK, REIMAGINED'],
 ['https://horizons-cdn.hostinger.com/7c1f02f6-995e-43bc-bfd0-5a5f307ddfb8/d080531a6ee2b006252f896343533d15.jpg','Handcrafted upcycled jewellery on display','04 / MATERIALS IN MOTION'],
 ['https://horizons-cdn.hostinger.com/7c1f02f6-995e-43bc-bfd0-5a5f307ddfb8/1a3cd5702f889383bd92c0d3d6fba8ae.jpg','A collection of upcycled stationery holders and crafts','05 / CREATIVE REUSE'],
 ['https://horizons-cdn.hostinger.com/7c1f02f6-995e-43bc-bfd0-5a5f307ddfb8/181dbfa55f71ed50527f05ea0cba408c.jpg','Colourful cork keychains','06 / SMALL DETAILS, NEW LIFE'],
 ['https://horizons-cdn.hostinger.com/7c1f02f6-995e-43bc-bfd0-5a5f307ddfb8/583d4337272929f1405dcf8a7f79e8ae.jpg','GO SCRAP recycled stationery collection','07 / A MORE THOUGHTFUL KIT'],
 ['https://horizons-cdn.hostinger.com/7c1f02f6-995e-43bc-bfd0-5a5f307ddfb8/8d30ffdce8cea1401706ef45f0bf4460.jpg','GO SCRAP doorstep recycling campaign','08 / RECYCLE TODAY']
];
export function CircularGallery(){return <section className="section circular-gallery" id="upcycling"><div className="section-label mono"><span>THE NEXT LIFE / UPCYCLING</span><span>WASTE IS ONLY THE BEGINNING</span></div><div className="section-heading"><h2>Made to be<br/><span>made again.</span></h2><p>From everyday scrap to useful objects and creative details, explore the possibilities of a circular future.</p></div><div className="gallery-grid">{images.map(([src,alt,label])=><figure key={src}><img src={src} alt={alt} loading="lazy"/><figcaption className="mono">{label}</figcaption></figure>)}</div></section>}
