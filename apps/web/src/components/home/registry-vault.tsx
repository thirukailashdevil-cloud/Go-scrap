import { ShieldCheck, ArrowUpRight } from 'lucide-react';
import { registry } from '@/data/registry';

export function RegistryVault() {
  return <section className="section registry" id="registry">
    <div className="section-label mono"><span>04 / CORPORATE & DPIIT REGISTRY VAULT</span><span>TRANSPARENCY IS OUR FOUNDATION.</span></div>
    <div className="section-heading"><h2>Accountable.<br/><span>By every measure.</span></h2><p>GO SCRAP is an initiative by<br/>ZOVIAL IMPERIUM PRIVATE LIMITED.</p></div>
    <div className="vault-grid">
      <div className="certificate">
        <div className="certificate-header"><ShieldCheck size={24}/><span className="mono">STARTUP INDIA / DPIIT RECOGNITION</span></div>
        <a className="certificate-image" href="https://horizons-cdn.hostinger.com/7c1f02f6-995e-43bc-bfd0-5a5f307ddfb8/screenshot-2026-07-06-220115-mxpOY.png" target="_blank" rel="noreferrer" aria-label="Open Startup India certificate in a new tab"><img src="https://horizons-cdn.hostinger.com/7c1f02f6-995e-43bc-bfd0-5a5f307ddfb8/screenshot-2026-07-06-220115-mxpOY.png" alt="Startup India certificate of recognition for Zovial Imperium Private Limited, certificate number DIPP270780"/><span className="mono">VIEW CERTIFICATE <ArrowUpRight size={14}/></span></a>
        <dl className="certificate-data mono"><div><dt>CERTIFICATE NO.</dt><dd>DIPP270780</dd></div><div><dt>ISSUED</dt><dd>06-07-2026</dd></div><div><dt>VALID UPTO</dt><dd>18-03-2036</dd></div><div><dt>INCORPORATED</dt><dd>19-03-2026</dd></div></dl>
        <p className="disclaimer">Registry details supplied by the company.</p>
      </div>
      <div className="registry-table"><p className="table-label mono">LEGAL ENTITY / MASTER RECORD</p><dl>{registry.map(([key,value])=><div key={key}><dt>{key}</dt><dd>{value}</dd></div>)}</dl><a className="text-link" href="https://www.zovial.in" target="_blank" rel="noreferrer">Visit parent company <ArrowUpRight size={17}/></a></div>
    </div>
  </section>;
}
