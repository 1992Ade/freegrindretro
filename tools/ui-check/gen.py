#!/usr/bin/env python3
"""Invented data for the interface check: no real account, nobody real."""
import json,time,sys
now=int(time.time()*1000); M=60000; H=60*M; D=24*H
FAR=now+30*D
def h(i): return 'a'*38+'%02d'%(i%16)
names=['Léo','Marc','','Tom 24','Sami','Nicolas-Alexandre','Yann','JB','Discret','Rui','Paul','Karim','Ben','Hugo','Lucas','Max']
def pid(i): return 1001+i
def cascade(i):
    d={'profileId':pid(i),'displayName':names[i%16],'distanceMeters':[120,430,950,1400,3200,8700,15000,42000][i%8],'primaryMediaHash':h(i) if i%7!=2 else None,
       'unreadCount':3 if i==1 else 0,'isFavorite':i in(0,5),'isVisiting':i==4,'rightNow':'ACTIVE' if i in(3,8) else 'NOT_ACTIVE'}
    if i%3==0: d['onlineUntil']=FAR
    else: d['lastOnline']=now-[5*M,40*M,3*H,2*D][i%4]
    return {'type':'full_profile_v1','data':d}
def profile(i,me=False):
    d={'profileId':str(999 if me else pid(i)),'displayName':'Adrien' if me else (names[i%16] or ''),'age':31 if me else 24+i,'showAge':True,'showPosition':True,'showTribes':True,'showDistance':True,'approximateDistance':False,'showOnMap':True,
     'aboutMe':"Bonjour ! J'aime la randonnée, le cinéma d'auteur et les longues soirées à refaire le monde. Je cherche des rencontres simples et respectueuses, on commence par un café ?",
     'height':178,'weight':74000,'bodyType':3,'sexualPosition':3,'ethnicity':5,'relationshipStatus':1,'nsfw':2,'hivStatus':3,'lastTestedDate':now-60*D,
     'profileTags':['hiking','movies','coffee'],'genders':[1],'pronouns':[1],'grindrTribes':[1,3],'tribesImInto':[2],'lookingFor':[2,3,4],'meetAt':[1,2],'sexualHealth':[1,2],'vaccines':[1,2],
     'medias':[{'mediaHash':h(i),'type':1,'state':1},{'mediaHash':h(i+5),'type':1,'state':1},{'mediaHash':h(i+9),'type':1,'state':1}],
     'socialNetworks':{'instagram':{'userId':'exemple'}},'distance':None if me else 950,'isFavorite':(not me) and i==0,'seen':now-12*M,'onlineUntil':FAR if i%3==0 else None,'isVisiting':i==4,'isNew':i==6,'rightNow':'ACTIVE' if i in(3,8) else 'NOT_ACTIVE',
     'travelPlans':[{'id':'t1','locationName':'Lisbonne','startDate':now+20*D,'endDate':now+27*D,'showOnProfile':True,'notes':''}],'profileType':'FULL'}
    return d
def part(i): return {'profileId':pid(i),'primaryMediaHash':h(i),'onlineUntil':FAR if i%3==0 else None,'lastOnline':now-2*H,'distanceMetres':[120,430,950,1400,3200,8700][i%6],'position':[3,1,2,4][i%4]}
def conv(i,typ,text,mine,ago,**k):
    d={'conversationId':f'999:{pid(i)}','name':names[i%16],'participants':[part(i)],'lastActivityTimestamp':now-ago,'unreadCount':0,'preview':{'type':typ,'text':text,'senderId':999 if mine else pid(i)},'muted':False,'pinned':False,'favorite':False}
    d.update(k); return {'type':'full_conversation_v1','data':d}
inbox=[conv(0,'Text','On se retrouve à 19 h devant le café ?',False,4*M,unreadCount=2,pinned=True,favorite=True),conv(1,'Text','Super, à tout à l’heure !',True,22*M),conv(3,'Image',None,False,50*M,unreadCount=1),
 conv(4,'Text','Je suis en déplacement cette semaine, mais je rentre vendredi et j’aimerais beaucoup te voir.',True,3*H),conv(5,'Audio',None,False,6*H,muted=True,favorite=True),conv(6,'Album',None,True,26*H),
 conv(2,'Location',None,False,2*D),conv(7,'ExpiringImage',None,False,3*D),conv(8,'Text','Bonne nuit',True,5*D),conv(9,'Text','Salut',False,9*D)]
def msg(n,mine,typ,body,ago,**k):
    d={'messageId':f'{now-ago}:00000000-0000-0000-0000-0000000000{n:02d}','conversationId':'999:1001','senderId':999 if mine else 1001,'timestamp':now-ago,'type':typ,'body':body,'unsent':False,'reactions':[]}
    d.update(k); return d
u=lambda i:'https://mock/'+h(i)
m1=msg(1,False,'Text',{'text':'Salut ! Belle photo de montagne, c’est où ?'},27*H)
msgs=[m1,msg(2,True,'Text',{'text':'Merci ! C’est dans le Vercors, j’y vais presque tous les étés avec des amis.'},26*H,replyToMessage=m1),
 msg(3,False,'Image',{'url':u(7),'width':480,'height':640,'mediaId':1},25*H),msg(4,True,'Audio',{'url':u(1),'length':14000},3*H),msg(5,False,'Audio',{'url':u(1),'length':32000},2*H+30*M),
 msg(6,False,'Location',{'lat':48.85,'lon':2.35},2*H),msg(7,True,'Text',{'text':'Parfait'},100*M,reactions=[{'profileId':1001,'reactionType':1}]),msg(8,False,'ExpiringImage',{'viewsRemaining':1},60*M),
 msg(9,False,'Album',{'albumId':501,'isViewable':True,'coverUrl':u(9),'ownerProfileId':1001},40*M),msg(10,True,'Text',{'text':'x'},30*M,unsent=True),msg(11,True,'Text',{'text':'À quelle heure ?'},20*M),msg(12,False,'Text',{'text':'On se retrouve à 19 h devant le café ?'},4*M)]
taps=[{'profileId':pid(i),'displayName':names[i%16],'profileImageMediaHash':h(i) if i!=2 else None,'onlineUntil':FAR if i%3==0 else None,'lastOnline':now-3*H,'isVisiting':i==4,'isFavorite':i==0,'tapType':i%3,'timestamp':now-(i+1)*50*M,'distance':300*(i+1),'age':25+i,'isMutual':i==1} for i in range(9)]
def view(i):
    d=dict(taps[i]); d.pop('tapType'); d['viewedCount']={'totalCount':i+1,'maxDisplayCount':99}; d['foundVia']='UNKNOWN'; d['sexualPosition']=3; d['rightNow']='NOT_ACTIVE'; return d
rn=[{'type':'post_v1','data':{'id':f'r{i}','profile':{'profileId':pid(i),'displayName':names[i],'mediaHash':h(i),'age':25+i,'distance':600*(i+1)},'text':['Dispo ce soir pour un verre, je reçois à deux pas du métro.','','Qui est motivé pour une balade maintenant ?','Libre jusqu’à minuit'][i%4],'hosting':i%2==0,'posted':now-(i+1)*11*M,'onlineUntil':FAR if i%2==0 else None,'distance':600*(i+1),
  'media':[{'data':{'thumbnailUrl':u(i+3),'fullImageUrl':u(i+3),'shouldBlur':i==4}}] if i%3!=1 else []}} for i in range(8)]
shared=[{'albumId':500+i,'albumName':'Vacances','ownerProfileId':pid(i),'profile':{'profileId':pid(i),'name':names[i] or 'Rui','profileUrl':u(i)},'coverContent':{'location':u(i+2),'contentType':'image/jpeg'},'imageCount':3+i,'videoCount':i%3,'hasUnseenContent':i in(0,2),'albumViewable':i!=5,'expiresAt':now+(i+1)*5*H if i%2 else None} for i in range(9)]
content=[{'contentId':i,'contentType':'video/mp4' if i==2 else 'image/jpeg','url':u(i),'thumbUrl':u(i),'coverUrl':u(i)} for i in range(7)]
mine=[{'albumId':700+i,'albumName':n,'content':content[:3+i],'contentCount':{'imageCount':2+i,'videoCount':1},'sharedCount':i} for i,n in enumerate(['Vacances','Sport'])]
settings={'incognito':False,'hideViewedMe':False,'approximateDistance':True,'locationSearchOptOut':False,'viewRightNowNsfw':True,'showOnMap':True,'showNudity':False}
R=[]
def r(m,p,b,s=200): R.append([m,p,s,b])
r('GET','^/v4/cascade',{'items':[cascade(i) for i in range(45)],'nextPage':None})
r('GET','^/v7/profiles/999',{'profiles':[profile(11,True)]})
for i in range(16): r('GET',f'^/v7/profiles/{pid(i)}$',{'profiles':[profile(i)]})
r('POST','^/v3/profiles',{'profiles':[profile(i) for i in range(12)]})
r('POST','^/v4/inbox',{'entries':inbox,'nextPage':None,'totalFullConversations':10})
r('GET','^/v5/chat/conversation/[^/]*/message',{'messages':list(reversed(msgs)),'lastReadTimestamp':now-90*M,'profile':{'profileId':1001,'name':'Léo','mediaHash':h(0),'onlineUntil':FAR,'distance':950,'isFavorite':True}})
r('GET','^/v5/chat/media/shared',{'images':[{'url':u(i),'mediaId':i,'createdTs':now-i*H} for i in range(5)]})
r('GET','^/v4/chat/media/drawer',[{'mediaId':i,'url':u(i),'contentType':'image/jpeg','createdTs':now-i*H,'used':i==1} for i in range(8)])
r('GET','^/v2/taps/received',{'profiles':taps}); r('GET','^/v7/views/list',{'profiles':[view(i) for i in range(6)],'previews':[{}]*12,'totalViewers':18})
r('GET','^/v1/interactions/taps/sent',{'profileIds':[1002]})
r('GET','^/v4/rightnow/feed',{'items':rn}); r('GET','^/v3/rightnow/active-post',{}); r('GET','^/v1/rightnow/entitlements',{'type':'GRANTED','count':1})
r('GET','^/v3/rightnow/profiles/1004',{'post':rn[0]['data']}); r('GET','^/v3/rightnow/profiles',{})
r('POST','^/v3/pressie-albums/feed',{'sharedAlbums':shared}); r('GET','^/v2/albums/shares',{'albums':[{'albumId':501,'albumName':'Vacances','contentCount':{'imageCount':4,'videoCount':1},'content':content[:1]}]})
r('GET','^/v1/albums',{'albums':mine}); r('GET','^/v3/albums/.*/view',{}); r('GET','^/v2/albums',{'content':content,'albumName':'Vacances'})
r('GET','^/v3/me/prefs/settings',settings); r('GET','^/v3/me/prefs$',{'phrases':{'p1':{'phrase':'Salut, ça va ?','frequency':3},'p2':{'phrase':'Je suis disponible ce soir, on prend un verre quelque part en ville ?','frequency':1}}})
r('GET','^/v1/hides',{'hides':[{'profileId':pid(i)} for i in (3,6,7)]}); r('GET','^/v3.1/me/blocks',{'blocking':[{'profileId':pid(i),'blockedTime':now-i*D} for i in (4,5,8)]})
r('GET','^/v1/favorites/notes',{'notes':[{'counterpartyId':1001,'notes':'Rencontré au ciné','phoneNumber':''}]})
r('GET','^/v1/visiting/home',{'name':'Paris','lat':48.85,'lon':2.35}); r('GET','^/v1/visiting/settings',{'setting':'AUTO'})
r('GET','^/v6/profiles/travel',{'travelPlans':[{'id':'t1','locationName':'Lisbonne','startDate':now+20*D,'endDate':now+27*D,'showOnProfile':True,'notes':'Une semaine, centre-ville'}]})
r('GET','^/public/v2/genders',[{'genderId':1,'gender':'Man','sortProfile':1},{'genderId':2,'gender':'Cis Man','sortProfile':2},{'genderId':5,'gender':'Trans Man','sortProfile':3}])
r('GET','^/v1/pronouns',[{'pronounId':1,'pronoun':'He/Him/His'},{'pronounId':2,'pronoun':'They/Them/Theirs'}])
r('GET','^/v1/tags',[{'language':'en','categoryCollection':[{'tags':[{'key':k,'text':t} for k,t in (('hiking','Hiking'),('movies','Movies'),('coffee','Coffee'),('travel','Travel'))]}]}])
r('GET','^/v3/places/search',{'places':[{'name':'Lyon','lat':45.76,'lon':4.84}]})
r('GET','^/v3/video-call',{}); r('.*','.*',{})
json.dump(R,open(sys.argv[1],'w'),ensure_ascii=False)
