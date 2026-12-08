import type { Route } from './+types/home';
import { seo } from '@/lib/seo';
import { HERO_IMAGE } from '@/constants/site';
import { Hero } from '@/components/home/hero';
import { MaterialIndex } from '@/components/home/material-index';
import { Founder } from '@/components/home/founder';
import { CommunityPortal } from '@/components/home/community-portal';
import { RegistryVault } from '@/components/home/registry-vault';
import { VisionMission } from '@/components/home/vision-mission';
import { CircularGallery } from '@/components/home/circular-gallery';
export function meta({ matches, location }: Route.MetaArgs) {
 return seo({matches,location},{title:'GO SCRAP — A Circular Future Starts Here',description:'Meet GO SCRAP, Universal Recycling Solutions by Zovial Imperium Private Limited. Explore responsible doorstep recycling and connect your community with our team in Chennai.',image:HERO_IMAGE,jsonLd:[{'@context':'https://schema.org','@type':'WebSite',name:'GO SCRAP',description:'Universal Recycling Solutions'},{'@context':'https://schema.org','@type':'Organization',name:'GO SCRAP',legalName:'ZOVIAL IMPERIUM PRIVATE LIMITED',email:'zovialprivatelimited@gmail.com',telephone:'+917092629836',address:{'@type':'PostalAddress',streetAddress:'No. 10 Ramanujakodam St., 2nd Flr, Old Washermenpet, Washermanpet',addressLocality:'Chennai, Tondiarpet Fort St George',addressRegion:'Tamil Nadu',postalCode:'600021',addressCountry:'IN'}}]});
}
export default function HomePage(){return <main><Hero/><MaterialIndex/><VisionMission/><CircularGallery/><Founder/><CommunityPortal/><RegistryVault/></main>}
