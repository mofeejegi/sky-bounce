package app.skybounce.render

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import app.skybounce.core.BedType
import app.skybounce.core.DashPlace
import app.skybounce.core.PickupKind
import org.jetbrains.compose.resources.DrawableResource
import skybounce.shared.generated.resources.allDrawableResources
import org.jetbrains.compose.resources.imageResource
import skybounce.shared.generated.resources.Res
import skybounce.shared.generated.resources.*

/**
 * All bitmap art. Files live in shared/src/commonMain/composeResources/drawable and are produced by
 * `node art/build.mjs` from the raw sheets in art/raw (see art/README.md). Every sprite is cut so
 * that its anchor is the centre of the image:
 *  - poses: the character's body centre (the 13-unit collision circle),
 *  - beds: the centre of the jumping mat's surface line,
 *  - pickups and clouds: the visual centre.
 */
class GameArt(
    /** One set per world (index = world): Earth, Space, the Moon, Mars, Jupiter (files named "storm"), Europa ("frost"). */
    val beds: List<Map<BedType, ImageBitmap>>,
    /** A crumbling trampoline in pieces, per world: drawn as it falls away after its one bounce. */
    val brokenBeds: List<ImageBitmap>,
    val pickups: Map<PickupKind, ImageBitmap>,
    val clouds: List<ImageBitmap>,
    /** The open air of each sky by zone id, very small: what is seen for the moment before the sky itself is in (see SkyShelf). */
    val airs: List<ImageBitmap>,
    /** Clouds that take their light live (see [Light]): five heaped ones and two thin ones that drift, and four broad heaps for floors of cloud. */
    val vapour: List<ImageBitmap>,
    val heaps: List<ImageBitmap>,
    /** The stars she collects, turning: 24 steps of half a turn, 6 to a row. */
    val starTurn: ImageBitmap,
    val bigStarTurn: ImageBitmap,
    /** The separate body pieces of the jointed character (see Rig.kt). */
    val parts: RigParts,
    /** Her, as she is in the game: her colours, her form and what the shop can dye (see Figure.kt). */
    val her: HerArt,
    val star: ImageBitmap,
    val bigStar: ImageBitmap,
    val rankIcon: ImageBitmap,
    val journalIcon: ImageBitmap,
    /** World-select globes (index = world) and journal keepsakes (index = zone id). */
    val planets: List<ImageBitmap>,
    val keepsakes: List<ImageBitmap>,
    /** A post of the gate into each world. */
    val gatePosts: List<ImageBitmap>,
    /** Hot air balloons of the balloon fields; the envelope is the same circle in each (see art/build.mjs). */
    val hotAir: List<ImageBitmap>,
    /** The hoop of the hoop runs: the middle of its ring is the middle of the image (see art/build.mjs). */
    val hoop: ImageBitmap,
    /** The tutorial's gesture hints: a hand with its thumb out (it presses, slides and flicks), and a phone held in a hand (it tilts). */
    val thumb: ImageBitmap,
    val tiltPhone: ImageBitmap,
    /** Background life, in the order of Sights.all (see Sights.kt and art/build.mjs). */
    val sights: List<ImageBitmap>,
    /** The floating ground that some of them stand on: ice, and red rock (see [GROUNDS]). */
    val isles: List<ImageBitmap>,
    /**
     * The flying sights, each as three pictures: the body, and a wing lying flat, its upper side and its
     * underside (swallow, goose, hawk). The game bends and beats the wings itself (see WingBeat.kt).
     */
    val birds: List<List<ImageBitmap>>,
    /** The round bodies of the slingshot runs, one per world and a golden spare. */
    val slings: List<ImageBitmap>,
    /** Falling rocks with a trampoline on top: the middle of the image is the mat's surface line. */
    val meteors: List<ImageBitmap>,
    /** Hailstones: two for each world, in the order of the worlds. */
    val hail: List<ImageBitmap>,
    /** Wisps of mist, each a short low curve: what the rising air of a thermal holds over her while it hails. */
    val mist: List<ImageBitmap>,
    /** The ice her boost and dash freeze under while a hailstone has her stunned: a sheet with no edge, to be cut to a button's shape. */
    val ice: ImageBitmap,
    /** A gale's sail: full of wind, slack, with her weight on it, and torn. She lands on the middle of each picture, and the wind blows to the right. */
    val sails: List<ImageBitmap>,
    /** The stripe of each of those alone, in grey, to be drawn over it in another colour. */
    val sailStripes: List<ImageBitmap>,
    /** A gale's gust, blowing to the right: the cloud at its front, and the streamers behind it. */
    val galeFront: ImageBitmap,
    val galeStreams: List<ImageBitmap>,
    /** The fiend of the chase: the painted parts of his jointed rig. */
    val keeper: KeeperParts,
    /** The spring launcher of the launcher puzzle, made of cloud, in pieces: the cushion she lands on, its coil, and the mound it stands on. */
    val launcher: List<ImageBitmap>,
    /** The lightning of a charged bounce: painted electric arcs, each bending round the middle of its picture. */
    val chargeArcs: List<ImageBitmap>,
    /** The seesaw puzzle: its plank (lying level, cushions at both ends) and its rock. */
    val seesaw: List<ImageBitmap>,
    /** The comic scenes of the Dash's result card (see DashOops.kt). */
    val oops: OopsArt,
    /** Small solid things: see Solids.kt. */
    val bits: BitsArt,
    val hoops: HoopArt,
    val air: AirArt,
) {
    /** Every bitmap, for [ready]. */
    val all: List<ImageBitmap> by lazy {
        beds.flatMap { it.values } + brokenBeds + pickups.values + clouds + airs + vapour + heaps + starTurn + bigStarTurn + parts.all + her.all +
            gatePosts + listOf(star, bigStar, rankIcon, journalIcon, thumb, tiltPhone) + planets + keepsakes + hotAir + hoop + sights + isles + slings + meteors + hail + mist + ice + sails + sailStripes + galeFront + galeStreams + keeper.all + chargeArcs + seesaw + launcher + oops.all + birds.flatten() + bits.all + hoops.all + air.all
    }

    /** What any run can show, whichever world it is in: the pictures sent to the graphics card ahead of play (see `Textures`). */
    val run: List<ImageBitmap> by lazy {
        parts.all + her.all + bits.all + hoops.all + air.all + gatePosts + listOf(star, starTurn, bigStarTurn, hoop) + pickups.values + vapour + heaps + hotAir + meteors + hail + mist + ice + sails + sailStripes + galeFront + galeStreams + slings + seesaw + launcher + chargeArcs + keeper.all + birds.flatten() + oops.all + clouds
    }

    /**
     * True once every picture has been decoded. On the web a picture is an empty 1x1 bitmap until
     * its file has arrived; everywhere else pictures load at once and this is true from the start.
     */
    val ready: Boolean by lazy { all.all { it.width > 1 } }
}

/**
 * The Keeper's body in pieces, for his jointed rig (KeeperRig.kt; cut by art/build.mjs from `keeper_parts`,
 * `keeper_faces` and `keeper_front`). [faces] are his whole head in its helmet with each face, all on one canvas:
 * scowling, shouting, gleeful, dazed. Both arms are the same two pieces, and both legs the same three.
 */
class KeeperParts(
    val faces: List<ImageBitmap>, val torso: ImageBitmap, val upperArm: ImageBitmap,
    val forearm: ImageBitmap, val thigh: ImageBitmap, val shin: ImageBitmap, val boot: ImageBitmap,
    /** His net in three pieces: the frame (handle and hoop), its bag hanging limp, and the bag full. */
    val hoop: ImageBitmap, val bag: ImageBitmap, val sack: ImageBitmap,
    /** His head and torso from straight in front, for the middle of a turn. */
    val headFront: ImageBitmap, val torsoFront: ImageBitmap,
) {
    val all: List<ImageBitmap> get() = faces + listOf(headFront, torsoFront, torso, upperArm, forearm, thigh, shin, boot, hoop, bag, sack)
}

class RigParts(
    /**
     * Her head with each face, indexed by [app.skybounce.game.Expression]. The first is her everyday
     * head; the rest are the reaction faces, which share a canvas and pivot of their own (see RigShape).
     */
    val heads: List<ImageBitmap>, val torso: ImageBitmap, val upperArm: ImageBitmap,
    val forearm: ImageBitmap, val hand: ImageBitmap, val thigh: ImageBitmap, val shin: ImageBitmap, val foot: ImageBitmap,
    /** Grey masks, the same size as the piece they cover, drawn tinted over it to change its colour. */
    val torsoScarf: ImageBitmap, val torsoJacket: ImageBitmap, val upperArmJacket: ImageBitmap, val forearmJacket: ImageBitmap,
    /** Her head and torso from straight in front, for the middle of a turn, and the torso's masks. */
    val headFront: ImageBitmap, val torsoFront: ImageBitmap, val torsoFrontScarf: ImageBitmap, val torsoFrontJacket: ImageBitmap,
    /** The inside of her jacket where it falls open in front, from the side and from the front: behind her legs. */
    val torsoInside: ImageBitmap, val torsoFrontInside: ImageBitmap,
) {
    val all: List<ImageBitmap> get() = heads + listOf(torso, upperArm, forearm, hand, thigh, shin, foot, torsoScarf, torsoJacket, upperArmJacket, forearmJacket,
        headFront, torsoFront, torsoFrontScarf, torsoFrontJacket, torsoInside, torsoFrontInside)
}

/** The pictures a browser unpacked beside the game as they arrived (see [fetchedAside]). Empty elsewhere, where Compose unpacks each when it is first asked for. */
internal object Unpacked {
    private val names by lazy { Res.allDrawableResources.entries.associate { (name, file) -> file to name } }
    private val ready = HashMap<DrawableResource, ImageBitmap>()

    operator fun get(file: DrawableResource): ImageBitmap? = ready[file]
    suspend fun fetch(file: DrawableResource): ImageBitmap? = Shrink.fetched(Res.getUri("drawable/${names[file]}.webp"))
    /** Fetches a picture of the game and keeps it for good. False if it has to be fetched the plain way. */
    suspend fun add(file: DrawableResource): Boolean { ready[file] = fetch(file) ?: return false; return true }
}

@Composable
private fun picture(file: DrawableResource): ImageBitmap = Unpacked[file] ?: imageResource(file)

@Composable
fun rememberGameArt(): GameArt {
    val beds = listOf(
        mapOf(
            BedType.Normal to picture(Res.drawable.bed_normal), BedType.Power to picture(Res.drawable.bed_power),
            BedType.Drift to picture(Res.drawable.bed_drift), BedType.Rotate to picture(Res.drawable.bed_rotate),
            BedType.Crumble to picture(Res.drawable.bed_crumble), BedType.Blink to picture(Res.drawable.bed_blink),
            BedType.Bumper to picture(Res.drawable.bed_bumper),
        ),
        mapOf(
            BedType.Normal to picture(Res.drawable.bed_space_normal), BedType.Power to picture(Res.drawable.bed_space_power),
            BedType.Drift to picture(Res.drawable.bed_space_drift), BedType.Rotate to picture(Res.drawable.bed_space_rotate),
            BedType.Crumble to picture(Res.drawable.bed_space_crumble), BedType.Blink to picture(Res.drawable.bed_space_blink),
            BedType.Bumper to picture(Res.drawable.bed_space_bumper),
        ),
        mapOf(
            BedType.Normal to picture(Res.drawable.bed_luna_normal), BedType.Power to picture(Res.drawable.bed_luna_power),
            BedType.Drift to picture(Res.drawable.bed_luna_drift), BedType.Rotate to picture(Res.drawable.bed_luna_rotate),
            BedType.Crumble to picture(Res.drawable.bed_luna_crumble), BedType.Blink to picture(Res.drawable.bed_luna_blink),
            BedType.Bumper to picture(Res.drawable.bed_luna_bumper),
        ),
        mapOf(
            BedType.Normal to picture(Res.drawable.bed_mars_normal), BedType.Power to picture(Res.drawable.bed_mars_power),
            BedType.Drift to picture(Res.drawable.bed_mars_drift), BedType.Rotate to picture(Res.drawable.bed_mars_rotate),
            BedType.Crumble to picture(Res.drawable.bed_mars_crumble), BedType.Blink to picture(Res.drawable.bed_mars_blink),
            BedType.Bumper to picture(Res.drawable.bed_mars_bumper),
        ),
        mapOf(
            BedType.Normal to picture(Res.drawable.bed_storm_normal), BedType.Power to picture(Res.drawable.bed_storm_power),
            BedType.Drift to picture(Res.drawable.bed_storm_drift), BedType.Rotate to picture(Res.drawable.bed_storm_rotate),
            BedType.Crumble to picture(Res.drawable.bed_storm_crumble), BedType.Blink to picture(Res.drawable.bed_storm_blink),
            BedType.Bumper to picture(Res.drawable.bed_storm_bumper),
        ),
        mapOf(
            BedType.Normal to picture(Res.drawable.bed_frost_normal), BedType.Power to picture(Res.drawable.bed_frost_power),
            BedType.Drift to picture(Res.drawable.bed_frost_drift), BedType.Rotate to picture(Res.drawable.bed_frost_rotate),
            BedType.Crumble to picture(Res.drawable.bed_frost_crumble), BedType.Blink to picture(Res.drawable.bed_frost_blink),
            BedType.Bumper to picture(Res.drawable.bed_frost_bumper),
        ),
    )
    val brokenBeds = listOf(
        picture(Res.drawable.bed_crumble_broken), picture(Res.drawable.bed_space_crumble_broken), picture(Res.drawable.bed_luna_crumble_broken),
        picture(Res.drawable.bed_mars_crumble_broken), picture(Res.drawable.bed_storm_crumble_broken), picture(Res.drawable.bed_frost_crumble_broken),
    )
    val pickups = mapOf(
        PickupKind.Spring to picture(Res.drawable.pickup_spring),
        PickupKind.Dash to picture(Res.drawable.pickup_dash),
        PickupKind.Bubble to picture(Res.drawable.pickup_bubble),
        PickupKind.Balloon to picture(Res.drawable.pickup_balloon),
    )
    val clouds = listOf(
        picture(Res.drawable.cloud_1), picture(Res.drawable.cloud_2), picture(Res.drawable.cloud_3),
        picture(Res.drawable.cloud_4), picture(Res.drawable.cloud_5), picture(Res.drawable.cloud_6),
    )
    val vapour = listOf(
        picture(Res.drawable.vapour_tower), picture(Res.drawable.vapour_broad), picture(Res.drawable.vapour_plump), picture(Res.drawable.vapour_low),
        picture(Res.drawable.vapour_wave), picture(Res.drawable.vapour_streak_a), picture(Res.drawable.vapour_streak_b),
    )
    val heaps = listOf(
        picture(Res.drawable.vapour_heap_a), picture(Res.drawable.vapour_heap_b), picture(Res.drawable.vapour_heap_c), picture(Res.drawable.vapour_heap_d),
    )
    val starTurn = picture(Res.drawable.star_turn)
    val bigStarTurn = picture(Res.drawable.bigstar_turn)
    val airs = listOf(
        picture(Res.drawable.still_lowlands), picture(Res.drawable.still_canopy),
        picture(Res.drawable.still_gardens), picture(Res.drawable.still_wildblue),
        picture(Res.drawable.still_aurora), picture(Res.drawable.still_orbit), picture(Res.drawable.still_moon), picture(Res.drawable.still_cosmos),
        picture(Res.drawable.still_luna1), picture(Res.drawable.still_luna2), picture(Res.drawable.still_luna3),
        picture(Res.drawable.still_mars1), picture(Res.drawable.still_mars2), picture(Res.drawable.still_mars3),
        picture(Res.drawable.still_storm1), picture(Res.drawable.still_storm2), picture(Res.drawable.still_storm3),
        picture(Res.drawable.still_frost1), picture(Res.drawable.still_frost2), picture(Res.drawable.still_frost3),
    )
    val parts = RigParts(
        listOf(
            picture(Res.drawable.part_head), picture(Res.drawable.part_head_joy), picture(Res.drawable.part_head_worried),
            picture(Res.drawable.part_head_grit),
        ),
        picture(Res.drawable.part_torso), picture(Res.drawable.part_upperarm),
        picture(Res.drawable.part_forearm), picture(Res.drawable.part_hand),
        picture(Res.drawable.part_thigh), picture(Res.drawable.part_shin), picture(Res.drawable.part_foot),
        picture(Res.drawable.part_torso_scarf), picture(Res.drawable.part_torso_jacket),
        picture(Res.drawable.part_upperarm_jacket), picture(Res.drawable.part_forearm_jacket),
        picture(Res.drawable.part_head_front), picture(Res.drawable.part_torso_front),
        picture(Res.drawable.part_torso_front_scarf), picture(Res.drawable.part_torso_front_jacket),
        picture(Res.drawable.part_torso_inside), picture(Res.drawable.part_torso_front_inside),
    )
    val herColours = picture(Res.drawable.her); val herForm = picture(Res.drawable.her_form); val herDye = picture(Res.drawable.her_dye)
    val her = remember(herColours, herForm, herDye) { HerArt(herColours, herForm, herDye) }
    val star = picture(Res.drawable.icon_star)
    val bigStar = picture(Res.drawable.icon_bigstar)
    val rankIcon = picture(Res.drawable.icon_rank)
    val journalIcon = picture(Res.drawable.icon_journal)
    val planets = listOf(
        picture(Res.drawable.planet_earth), picture(Res.drawable.planet_space), picture(Res.drawable.planet_moon), picture(Res.drawable.planet_mars),
        picture(Res.drawable.planet_storm), picture(Res.drawable.planet_frost),
    )
    val keepsakes = listOf(
        picture(Res.drawable.keepsake_0), picture(Res.drawable.keepsake_1), picture(Res.drawable.keepsake_2), picture(Res.drawable.keepsake_3),
        picture(Res.drawable.keepsake_4), picture(Res.drawable.keepsake_orbit), picture(Res.drawable.keepsake_5), picture(Res.drawable.keepsake_6), picture(Res.drawable.keepsake_7),
        picture(Res.drawable.keepsake_8), picture(Res.drawable.keepsake_9), picture(Res.drawable.keepsake_10), picture(Res.drawable.keepsake_11),
        picture(Res.drawable.keepsake_12), picture(Res.drawable.keepsake_13), picture(Res.drawable.keepsake_14), picture(Res.drawable.keepsake_15),
        picture(Res.drawable.keepsake_16), picture(Res.drawable.keepsake_17), picture(Res.drawable.keepsake_18),
    )
    val gatePosts = listOf(
        picture(Res.drawable.gate_post_0), picture(Res.drawable.gate_post_space), picture(Res.drawable.gate_post_1), picture(Res.drawable.gate_post_2), picture(Res.drawable.gate_post_3), picture(Res.drawable.gate_post_4),
    )
    val hotAir = listOf(
        picture(Res.drawable.hotair_1), picture(Res.drawable.hotair_2),
        picture(Res.drawable.hotair_3), picture(Res.drawable.hotair_4),
    )
    val hoop = picture(Res.drawable.hoop)
    val thumb = picture(Res.drawable.icon_thumb)
    val tiltPhone = picture(Res.drawable.icon_tilt)
    val isles = listOf(picture(Res.drawable.isle_ice), picture(Res.drawable.isle_rock))
    val sights = listOf(
        picture(Res.drawable.sight_0), picture(Res.drawable.sight_1), picture(Res.drawable.sight_2), picture(Res.drawable.sight_3),
        picture(Res.drawable.sight_4), picture(Res.drawable.sight_5), picture(Res.drawable.sight_6), picture(Res.drawable.sight_7),
        picture(Res.drawable.sight_8), picture(Res.drawable.sight_9), picture(Res.drawable.sight_10), picture(Res.drawable.sight_11),
        picture(Res.drawable.sight_12), picture(Res.drawable.sight_13), picture(Res.drawable.sight_14), picture(Res.drawable.sight_15),
        picture(Res.drawable.sight_16), picture(Res.drawable.sight_17), picture(Res.drawable.sight_18), picture(Res.drawable.sight_19),
        picture(Res.drawable.sight_20), picture(Res.drawable.sight_21), picture(Res.drawable.sight_22), picture(Res.drawable.sight_23),
        picture(Res.drawable.sight_24), picture(Res.drawable.sight_25), picture(Res.drawable.sight_26), picture(Res.drawable.sight_27),
        picture(Res.drawable.sight_28), picture(Res.drawable.sight_29), picture(Res.drawable.sight_30), picture(Res.drawable.sight_31),
    )
    val birds = listOf(
        listOf(picture(Res.drawable.fly_swallow_body), picture(Res.drawable.fly_swallow_over), picture(Res.drawable.fly_swallow_under)),
        listOf(picture(Res.drawable.fly_goose_body), picture(Res.drawable.fly_goose_over), picture(Res.drawable.fly_goose_under)),
        listOf(picture(Res.drawable.fly_hawk_body), picture(Res.drawable.fly_hawk_over), picture(Res.drawable.fly_hawk_under)),
    )
    val slings = listOf(
        picture(Res.drawable.sling_0), picture(Res.drawable.sling_1), picture(Res.drawable.sling_2),
        picture(Res.drawable.sling_3), picture(Res.drawable.sling_4), picture(Res.drawable.sling_5),
    )
    val hail = listOf(
        picture(Res.drawable.hail_0), picture(Res.drawable.hail_1), picture(Res.drawable.hail_0), picture(Res.drawable.hail_1), // (the same ice falls in Space as on Earth)
        picture(Res.drawable.hail_2), picture(Res.drawable.hail_3), picture(Res.drawable.hail_4),
        picture(Res.drawable.hail_5), picture(Res.drawable.hail_6), picture(Res.drawable.hail_7), picture(Res.drawable.hail_8), picture(Res.drawable.hail_9),
    )
    val mist = listOf(picture(Res.drawable.hail_mist_0), picture(Res.drawable.hail_mist_1), picture(Res.drawable.hail_mist_2))
    val ice = picture(Res.drawable.hail_ice)
    val meteors = listOf(
        picture(Res.drawable.meteor_0), picture(Res.drawable.meteor_1), picture(Res.drawable.meteor_2), picture(Res.drawable.meteor_3),
    )
    val sails = listOf(picture(Res.drawable.sail_full), picture(Res.drawable.sail_slack), picture(Res.drawable.sail_struck), picture(Res.drawable.sail_torn))
    val sailStripes = listOf(picture(Res.drawable.sail_full_stripe), picture(Res.drawable.sail_slack_stripe), picture(Res.drawable.sail_struck_stripe), picture(Res.drawable.sail_torn_stripe))
    val galeFront = picture(Res.drawable.gale_front)
    val galeStreams = listOf(
        picture(Res.drawable.gale_stream_0), picture(Res.drawable.gale_stream_1), picture(Res.drawable.gale_stream_2), picture(Res.drawable.gale_stream_3),
    )
    val keeper = KeeperParts(
        listOf(picture(Res.drawable.keeper_face_0), picture(Res.drawable.keeper_face_1), picture(Res.drawable.keeper_face_2), picture(Res.drawable.keeper_face_3)),
        picture(Res.drawable.keeper_torso), picture(Res.drawable.keeper_upperarm),
        picture(Res.drawable.keeper_forearm), picture(Res.drawable.keeper_thigh), picture(Res.drawable.keeper_shin), picture(Res.drawable.keeper_boot),
        picture(Res.drawable.keeper_hoop), picture(Res.drawable.keeper_bag), picture(Res.drawable.keeper_sack),
        picture(Res.drawable.keeper_head_front), picture(Res.drawable.keeper_torso_front),
    )
    val launcher = listOf(picture(Res.drawable.launcher_plate), picture(Res.drawable.launcher_spring), picture(Res.drawable.launcher_base))
    val seesaw = listOf(picture(Res.drawable.seesaw_plank), picture(Res.drawable.seesaw_rock))
    val chargeArcs = listOf(
        picture(Res.drawable.charge_arc_0), picture(Res.drawable.charge_arc_1), picture(Res.drawable.charge_arc_2), picture(Res.drawable.charge_arc_3),
        picture(Res.drawable.charge_arc_4), picture(Res.drawable.charge_arc_5), picture(Res.drawable.charge_arc_6), picture(Res.drawable.charge_arc_7),
    )
    val oops = OopsArt(
        mapOf(
            DashPlace.Meteors to OopsPose(picture(Res.drawable.oops_bored), picture(Res.drawable.oops_bored_scarf), picture(Res.drawable.oops_bored_jacket)),
            DashPlace.Hail to OopsPose(picture(Res.drawable.oops_frozen), picture(Res.drawable.oops_frozen_scarf), null),
            DashPlace.Keeper to OopsPose(picture(Res.drawable.oops_sulk), picture(Res.drawable.oops_sulk_scarf), picture(Res.drawable.oops_sulk_jacket)),
            DashPlace.Trampolines to OopsPose(picture(Res.drawable.oops_worn), picture(Res.drawable.oops_worn_scarf), picture(Res.drawable.oops_worn_jacket)),
        ),
        keeper = picture(Res.drawable.oops_keeper), popped = picture(Res.drawable.oops_popped),
        heads = listOf(
            picture(Res.drawable.oops_head_yell), picture(Res.drawable.oops_head_strain), picture(Res.drawable.oops_head_dazed),
            picture(Res.drawable.oops_head_uhoh), picture(Res.drawable.oops_head_wince), picture(Res.drawable.oops_head_fedup),
        ),
        // (how tall each is follows from its wrist, which is as thick as the end of her forearm; art/build.mjs prints it and the joint)
        hands = listOf(
            Piece(picture(Res.drawable.oops_fist), 5.4f, 0.568f, 0.195f), Piece(picture(Res.drawable.oops_splayed), 6.9f, 0.494f, 0.153f),
            Piece(picture(Res.drawable.oops_flat), 5.1f, 0.139f, 0.209f),
        ),
        blink = picture(Res.drawable.oops_blink), parasol = picture(Res.drawable.oops_parasol), limp = picture(Res.drawable.oops_limp),
    )
    // imageResource returns the same bitmap once loaded, so the art is built once and then reused
    val bits = BitsArt(
        picture(Res.drawable.bits_balloon), picture(Res.drawable.bits_scrap), picture(Res.drawable.bits_paper),
        picture(Res.drawable.bits_seed), picture(Res.drawable.bits_ice), picture(Res.drawable.bits_dust),
    )
    val hoops = HoopArt(
        listOf(
            picture(Res.drawable.hoop_ring_0), picture(Res.drawable.hoop_ring_1), picture(Res.drawable.hoop_ring_2), picture(Res.drawable.hoop_ring_3), picture(Res.drawable.hoop_ring_4), picture(Res.drawable.hoop_ring_5),
        ),
        picture(Res.drawable.hoop_flags), picture(Res.drawable.hoop_lamps),
    )
    val air = AirArt(
        picture(Res.drawable.air_puffs), picture(Res.drawable.air_ring),
        picture(Res.drawable.air_launcher_base), picture(Res.drawable.air_launcher_plate), picture(Res.drawable.air_launcher_spring), picture(Res.drawable.air_launcher_gold),
        picture(Res.drawable.air_seesaw_wood), picture(Res.drawable.air_seesaw_cushions), picture(Res.drawable.air_seesaw_rock),
        listOf(picture(Res.drawable.fire_tail_a), picture(Res.drawable.fire_tail_b)), picture(Res.drawable.fire_jet),
    )
    return remember(beds, brokenBeds, pickups, clouds, airs, vapour, heaps, starTurn, bigStarTurn, parts.all, her, star, bigStar, rankIcon, journalIcon, planets, keepsakes, gatePosts, hotAir, hoop, thumb, tiltPhone, sights, isles, birds[0], birds[1], birds[2], slings, meteors, hail, mist, ice, sails, sailStripes, galeFront, galeStreams, keeper.all, launcher, chargeArcs, seesaw, oops.all, bits.all, hoops.all, air.all) {
        GameArt(beds, brokenBeds, pickups, clouds, airs, vapour, heaps, starTurn, bigStarTurn, parts, her, star, bigStar, rankIcon, journalIcon, planets, keepsakes, gatePosts, hotAir, hoop, thumb, tiltPhone, sights, isles, birds, slings, meteors, hail, mist, ice, sails, sailStripes, galeFront, galeStreams, keeper, launcher, chargeArcs, seesaw, oops, bits, hoops, air)
    }
}
