import { ArrowUpRight, Menu, Recycle, X } from 'lucide-react';
import { APP_URL } from '@/constants/site';
import { useDisclosure } from '@/hooks/use-disclosure';

const navLinks = [
	{ href: '#mission', label: 'Our mission' },
	{ href: '#materials', label: 'Materials' },
	{ href: '#community', label: 'Community' },
	{ href: '#registry', label: 'Registry' },
];

export function SiteHeader() {
	const menu = useDisclosure({ lockScroll: true, closeOnNavigate: true });
	return (
		<header className="system-header">
			<a className="brand" href="#">
				<Recycle size={29} />
				<strong>GO SCRAP</strong>
				<span>// SYS_01</span>
			</a>
			<nav aria-label="Main navigation">
				{navLinks.map((l) => (
					<a key={l.href} href={l.href}>
						{l.label}
					</a>
				))}
			</nav>
			<div className="header-status mono">
				<i className="live-dot" />
				24/7 DOORSTEP PICKUP: <b>ACTIVE</b>
			</div>
			<a className="btn green" href={APP_URL} target="_blank" rel="noreferrer">
				GET THE APP <ArrowUpRight size={17} />
			</a>
			<button
				type="button"
				className="menu-btn"
				{...menu.triggerProps}
				aria-label={menu.isOpen ? 'Close menu' : 'Open menu'}
			>
				{menu.isOpen ? <X size={22} /> : <Menu size={22} />}
			</button>
			{menu.isOpen && (
				<div className="mobile-menu" {...menu.panelProps} role="dialog" aria-label="Site menu">
					<nav aria-label="Mobile navigation">
						{navLinks.map((l) => (
							<a key={l.href} href={l.href} onClick={menu.close}>
								<span className="mono">{`0${navLinks.indexOf(l) + 1}`}</span>
								{l.label}
							</a>
						))}
					</nav>
					<a className="btn green" href={APP_URL} target="_blank" rel="noreferrer" onClick={menu.close}>
						GET THE GO SCRAP APP <ArrowUpRight size={18} />
					</a>
					<p className="mono">
						<i className="live-dot" /> 24/7 DOORSTEP PICKUP: ACTIVE
					</p>
				</div>
			)}
		</header>
	);
}
