package mods.eln.lift

/** Frame bounds include the two rings. Only the twelve edges are required. */
data class ShaftFrame(val x:Int,val y:Int,val z:Int,val east:Int,val top:Int,val south:Int) {
    val width get() = east-x-1
    val depth get() = south-z-1

    companion object {
        fun find(px:Int,py:Int,pz:Int,rail:(Int,Int,Int)->Boolean):ShaftFrame? {
            if (!rail(px,py,pz)) return null
            var x=px
            var y=py
            var z=pz
            // A point on a horizontal beam must first reach a post.
            while (rail(x-1,y,z)) x--
            while (rail(x,y,z-1)) z--
            while (rail(x,y-1,z)) y--
            while (rail(x-1,y,z)) x--
            while (rail(x,y,z-1)) z--
            var east=x
            var south=z
            var top=y
            while (rail(east+1,y,z)) east++
            while (rail(x,y,south+1)) south++
            while (rail(x,top+1,z)) top++
            if (east-x<2 || south-z<2 || top-y<4) return null
            if (px !in x..east || py !in y..top || pz !in z..south) return null
            for (h in listOf(y,top)) {
                for (i in x..east) if (!rail(i,h,z) || !rail(i,h,south)) return null
                for (k in z..south) if (!rail(x,h,k) || !rail(east,h,k)) return null
            }
            for (i in listOf(x,east)) for (k in listOf(z,south))
                for (h in y+1 until top) if (!rail(i,h,k)) return null
            return ShaftFrame(x,y,z,east,top,south)
        }
    }
}
