import {useState,useRef} from 'react'
import {api} from './accountClient'
type Quote={subtotal:number;discount:number;giftAmount:number;amount:number;fee:number;tax:number}
export default function Checkout({reservationId,onDone}:{reservationId:string;onDone:()=>void}){
 const [coupon,setCoupon]=useState(''),[gift,setGift]=useState(false),[quote,setQuote]=useState<Quote|null>(null),[busy,setBusy]=useState(false),[message,setMessage]=useState(''),[booking,setBooking]=useState('')
 const attempt=useRef({body:'',key:crypto.randomUUID()})
 const payload={reservationId,coupon,useGiftCard:gift}
 async function review(){setBusy(true);setMessage('');try{setQuote(await (await api('/me/checkout/quote','POST',payload)).json())}catch(e){setQuote(null);setMessage((e as Error).message)}finally{setBusy(false)}}
 async function pay(fail:boolean){setBusy(true);setMessage('');const body=JSON.stringify({...payload,simulateFailure:fail});if(attempt.current.body!==body)attempt.current={body,key:crypto.randomUUID()}
  try{const r=await(await api('/me/checkout','POST',{...payload,key:attempt.current.key,simulateFailure:fail})).json();if(r.status==='SUCCEEDED'){setBooking(r.booking_id);onDone()}else{setMessage('Simulated payment failed. No booking was confirmed. You can retry while your hold is active.');attempt.current={body:'',key:crypto.randomUUID()}}}catch(e){setMessage((e as Error).message)}finally{setBusy(false)}
 }
 if(booking)return <div className="checkout-success" role="status"><strong>Demo booking confirmed</strong><p>No real money was charged. This booking is not valid for admission to a real venue.</p><a href={'/bookings#'+booking}>View booking and ticket</a></div>
 return <div className="demo-checkout"><h3>Payment summary</h3><p>DEMO · simulated payment only. No card or UPI details needed.</p><label>Coupon<input value={coupon} disabled={busy} placeholder="WELCOME10" maxLength={32} onChange={e=>{setCoupon(e.target.value);setQuote(null)}}/></label><label><input type="checkbox" checked={gift} disabled={busy} onChange={e=>{setGift(e.target.checked);setQuote(null)}}/>Use my demo gift-card balance</label><small>Create a free demo gift card in <a href="/bookings">My bookings</a>.</small><button disabled={busy} onClick={review}>Review total</button>
 {quote&&<><dl><div><dt>Order amount</dt><dd>₹{Number(quote.subtotal).toFixed(2)}</dd></div><div><dt>Coupon discount</dt><dd>−₹{Number(quote.discount).toFixed(2)}</dd></div><div><dt>Demo gift card</dt><dd>−₹{Number(quote.giftAmount).toFixed(2)}</dd></div><div><dt>Fees / taxes</dt><dd>₹0.00 / ₹0.00</dd></div><div><dt>Simulated amount</dt><dd>₹{Number(quote.amount).toFixed(2)}</dd></div></dl><button className="cinema-book" disabled={busy} onClick={()=>pay(false)}>{busy?'Processing…':'Confirm demo booking'}</button><button disabled={busy} onClick={()=>pay(true)}>Test payment failure</button></>}
 {message&&<p role="alert">{message}</p>}</div>
}
