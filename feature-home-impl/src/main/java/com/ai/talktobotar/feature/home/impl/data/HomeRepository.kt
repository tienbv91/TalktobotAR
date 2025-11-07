package com.ai.talktobotar.feature.home.impl.data
import com.ai.talktobotar.feature.home.impl.model.Character
import com.ai.talktobotar.feature.home.impl.model.Action
import javax.inject.Inject
import com.ai.talktobotar.core.designsystem.R
internal interface HomeRepository {
    fun getCharacters(): List<Character>
}

internal class HomeRepositoryImpl @Inject constructor(
    // inject datasource/dao/api nếu có
) : HomeRepository {
    override fun getCharacters(): List<Character> = demo()
}

private fun demo() = listOf(
    Character(id = 1, name = "AJ",       image = R.drawable.claire, progress = 26, glbAssetPath = "models/aj.glb"),
    Character(id = 2, name = "CLAIRE",   image = R.drawable.claire, progress = 26, glbAssetPath = "models/claire.glb",
        actions = setOf(Action.JUMP, Action.DODGE),
        actionGlbs = mapOf(Action.JUMP to "models/claire_jump.glb", Action.DODGE to "models/claire_dodge.glb")),
    Character(id = 3, name = "MICHELLE", image = R.drawable.claire, progress = 26, glbAssetPath = "models/michel.glb")
)